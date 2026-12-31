begin;

create table if not exists public.profiles (
  user_id uuid primary key references auth.users(id) on delete cascade,
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);

create or replace function public.smartpay_new_profile() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  insert into public.profiles(user_id) values (new.id) on conflict do nothing;
  return new;
end;
$$;
revoke all on function public.smartpay_new_profile() from public, anon, authenticated;
create or replace trigger smartpay_profile_created after insert on auth.users
for each row execute function public.smartpay_new_profile();
insert into public.profiles(user_id) select id from auth.users on conflict do nothing;

create table if not exists public.wallet_transactions (
  user_id uuid not null references public.profiles(user_id) on delete cascade,
  record_key text collate "C" not null check (length(record_key) between 1 and 200),
  version text collate "C" not null check (version ~ '^[0-9]{15}-[0-9a-f-]{36}$'),
  deleted boolean not null,
  title text, amount bigint, date date, category text, income boolean, review boolean, source text,
  primary key (user_id,record_key),
  check (category is null or category in ('FOOD','SHOPPING','TRANSPORT','HOUSING','OTHER')),
  check (deleted or (title is not null and amount is not null and amount > 0 and date is not null
    and income is not null and review is not null and source is not null))
);

create table if not exists public.wallet_budgets (
  user_id uuid not null references public.profiles(user_id) on delete cascade,
  record_key text collate "C" not null check (record_key ~ '^[0-9]{4}-(0[1-9]|1[0-2])/(FOOD|SHOPPING|TRANSPORT|HOUSING|OTHER)$'),
  version text collate "C" not null check (version ~ '^[0-9]{15}-[0-9a-f-]{36}$'),
  amount bigint not null check (amount between 0 and 999999999999),
  primary key (user_id,record_key)
);

create or replace function public.smartpay_keep_latest() returns trigger
language plpgsql set search_path = '' as $$
begin
  if new.user_id <> old.user_id or new.record_key <> old.record_key then
    raise exception 'Immutable record identity';
  end if;
  if new.version <= old.version then return null; end if;
  return new;
end;
$$;
revoke all on function public.smartpay_keep_latest() from public, anon, authenticated;
create or replace trigger smartpay_transaction_revision before update on public.wallet_transactions
for each row execute function public.smartpay_keep_latest();
create or replace trigger smartpay_budget_revision before update on public.wallet_budgets
for each row execute function public.smartpay_keep_latest();

alter table public.profiles enable row level security;
alter table public.wallet_transactions enable row level security;
alter table public.wallet_budgets enable row level security;
revoke all on public.profiles, public.wallet_transactions, public.wallet_budgets from public, anon, authenticated;
grant select on public.profiles to authenticated;
grant select, insert, update on public.wallet_transactions, public.wallet_budgets to authenticated;

do $$
declare tab text;
begin
  if not exists (select from pg_policies where schemaname='public' and tablename='profiles' and policyname='smartpay_own_profile') then
    create policy smartpay_own_profile on public.profiles for select to authenticated using (user_id = (select auth.uid()));
  end if;
  foreach tab in array array['wallet_transactions','wallet_budgets'] loop
    if not exists (select from pg_policies where schemaname='public' and tablename=tab and policyname='smartpay_own_wallet') then
      execute format('create policy smartpay_own_wallet on public.%I for all to authenticated
        using (user_id = (select auth.uid()) and exists (select from public.profiles where user_id=(select auth.uid()) and is_active))
        with check (user_id = (select auth.uid()) and exists (select from public.profiles where user_id=(select auth.uid()) and is_active))', tab);
    end if;
  end loop;
end;
$$;
commit;
