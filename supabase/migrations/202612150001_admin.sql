-- SmartPay administration. Run after the two wallet migrations.
begin;

create schema if not exists smartpay_private;
revoke all on schema smartpay_private from public, anon, authenticated;

create table if not exists smartpay_private.administrators (
  user_id uuid primary key references public.profiles(user_id) on delete cascade,
  granted_at timestamptz not null default now()
);
create table if not exists smartpay_private.moderation_log (
  id bigint generated always as identity primary key,
  actor_id uuid not null,
  target_id uuid not null,
  is_active boolean not null,
  reason text not null check (char_length(reason) between 1 and 300),
  changed_at timestamptz not null default now()
);
create index if not exists smartpay_log_target on smartpay_private.moderation_log(target_id, id desc);
alter table smartpay_private.administrators enable row level security;
alter table smartpay_private.moderation_log enable row level security;
revoke all on smartpay_private.administrators, smartpay_private.moderation_log from public, anon, authenticated;

-- Never trust a role from client-editable user metadata.
create or replace function smartpay_private.check_admin() returns void
language plpgsql stable security definer set search_path = '' as $$
begin
  if not exists (
    select 1 from smartpay_private.administrators a
    join public.profiles p using (user_id)
    join auth.users u on u.id = a.user_id
    where a.user_id = auth.uid() and p.is_active and u.email_confirmed_at is not null
  ) then
    raise exception 'SmartPay admin required' using errcode = '42501';
  end if;
end;
$$;
revoke all on function smartpay_private.check_admin() from public, anon, authenticated;

create or replace view smartpay_private.directory as
select p.user_id, p.is_active, u.email, u.created_at, u.last_sign_in_at,
  u.email_confirmed_at is not null as confirmed,
  left(coalesce(nullif(btrim(u.raw_user_meta_data->>'display_name'), ''),
      nullif(btrim(u.raw_user_meta_data->>'full_name'), ''),
      nullif(btrim(u.raw_user_meta_data->>'name'), ''), split_part(u.email, '@', 1), 'Người dùng'), 60) as display_name,
  a.user_id is not null as is_admin,
  coalesce((select max(l.id) from smartpay_private.moderation_log l where l.target_id = p.user_id), 0)::text as revision
from public.profiles p join auth.users u on p.user_id = u.id
left join smartpay_private.administrators a using (user_id);
revoke all on smartpay_private.directory from public, anon, authenticated;

create or replace function public.smartpay_admin_users(
  p_query text default '', p_status text default 'all', p_page integer default 1
) returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare
  result jsonb;
  search_text text := lower(btrim(coalesce(p_query, '')));
begin
  perform smartpay_private.check_admin();
  if p_status not in ('all','active','locked') or p_page is null or p_page < 1 or char_length(search_text) > 150 then
    raise exception 'Invalid directory filters' using errcode = '22023';
  end if;
  with matches as (
    select d.* from smartpay_private.directory d
    where (p_status = 'all' or d.is_active = (p_status = 'active'))
      and (search_text = '' or strpos(lower(d.email), search_text) > 0
           or strpos(lower(d.display_name), search_text) > 0 or d.user_id::text = search_text)
  ), paged as (
    select * from matches order by created_at desc, user_id limit 10 offset (p_page::bigint - 1) * 10
  )
  select jsonb_build_object('total', (select count(*) from matches), 'items',
      coalesce((select jsonb_agg(paged order by created_at desc, user_id) from paged), '[]'::jsonb))
    into result;
  return result;
end;
$$;

create or replace function public.smartpay_admin_activity(p_page integer default 1)
returns jsonb language plpgsql stable security definer set search_path = '' as $$
declare result jsonb;
begin
  perform smartpay_private.check_admin();
  if p_page is null or p_page < 1 then raise exception 'Invalid page' using errcode = '22023'; end if;
  with events as (
    select l.id, l.is_active, l.reason, l.changed_at,
      coalesce(actor.email, l.actor_id::text) as actor, coalesce(target.email, l.target_id::text) as target
    from smartpay_private.moderation_log l
    left join auth.users actor on actor.id = l.actor_id left join auth.users target on target.id = l.target_id
    order by l.id desc limit 10 offset (p_page::bigint - 1) * 10
  )
  select jsonb_build_object('total', (select count(*) from smartpay_private.moderation_log), 'items',
    coalesce((select jsonb_agg(events order by id desc) from events), '[]'::jsonb)) into result;
  return result;
end;
$$;

create or replace function public.smartpay_admin_overview() returns jsonb
language plpgsql stable security definer set search_path = '' as $$
declare
  today date := (now() at time zone 'Asia/Ho_Chi_Minh')::date;
  result jsonb;
begin
  perform smartpay_private.check_admin();
  with registrations as (
    select (u.created_at at time zone 'Asia/Ho_Chi_Minh')::date as day, count(*) as amount
    from auth.users u join public.profiles p on u.id = p.user_id
    where u.created_at >= ((today - 29)::timestamp at time zone 'Asia/Ho_Chi_Minh') group by 1
  ), daily as (
    select today - n as day, coalesce(r.amount, 0) as amount
    from generate_series(0,29) as days(n) left join registrations r on r.day = today - n
  )
  select jsonb_build_object(
    'me', (select to_jsonb(d) from smartpay_private.directory d where d.user_id = auth.uid()),
    'total', count(*), 'active', count(*) filter (where is_active),
    'daily', (select jsonb_agg(daily order by day) from daily),
    'recent', (select jsonb_agg(latest order by created_at desc, user_id) from
      (select * from smartpay_private.directory order by created_at desc, user_id limit 5) latest),
    'checked_at', now(),
    'tables', (select jsonb_object_agg(c.relname, c.relrowsecurity) from pg_catalog.pg_class c
      join pg_catalog.pg_namespace n on n.oid = c.relnamespace
      where n.nspname = 'public' and c.relname in ('profiles','wallet_budgets','wallet_transactions'))
  ) into result from public.profiles;
  return result;
end;
$$;

create or replace function public.smartpay_admin_set_active(
  p_user_id uuid, p_active boolean, p_reason text, p_revision text
) returns void language plpgsql security definer set search_path = '' as $$
declare
  was_active boolean;
  latest text;
  reason text := regexp_replace(p_reason, '^[[:space:]]+|[[:space:]]+$', '', 'g');
begin
  perform smartpay_private.check_admin();
  if p_active is null or reason is null or char_length(reason) not between 1 and 300 then
    raise exception 'A moderation reason is required' using errcode = '22023';
  end if;
  select is_active into was_active from public.profiles where user_id = p_user_id for update;
  if not found then raise exception 'Account missing' using errcode = 'P0002'; end if;
  if exists (select 1 from smartpay_private.administrators where user_id = p_user_id) then
    raise exception 'Protected administrator' using errcode = '42501';
  end if;
  select coalesce(max(id),0)::text into latest from smartpay_private.moderation_log where target_id = p_user_id;
  if latest is distinct from p_revision or was_active = p_active then
    raise exception 'Account status changed' using errcode = '40001';
  end if;
  update public.profiles set is_active = p_active where user_id = p_user_id;
  insert into smartpay_private.moderation_log(actor_id, target_id, is_active, reason)
    values (auth.uid(), p_user_id, p_active, reason);
end;
$$;

revoke all on function public.smartpay_admin_users(text,text,integer), public.smartpay_admin_activity(integer),
  public.smartpay_admin_overview(), public.smartpay_admin_set_active(uuid,boolean,text,text) from public, anon, authenticated;
grant execute on function public.smartpay_admin_users(text,text,integer), public.smartpay_admin_activity(integer),
  public.smartpay_admin_overview(), public.smartpay_admin_set_active(uuid,boolean,text,text) to authenticated;
notify pgrst, 'reload schema';
commit;
