begin;

-- A balance checkpoint is immutable. Retrying a device upload cannot add its delta twice.
create table if not exists public.wallet_balances (
  user_id uuid not null references public.profiles(user_id) on delete cascade,
  record_key text collate "C" not null check (record_key ~ '^[0-9]{15}-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'),
  amount bigint not null check (amount between 0 and 999999999999),
  net_at_save bigint not null check (net_at_save between -99999999999999999 and 99999999999999999),
  previous_balance bigint check (previous_balance between -299999999999999999 and 299999999999999999),
  primary key (user_id, record_key)
);

alter table public.wallet_balances enable row level security;
revoke all on public.wallet_balances from public, anon, authenticated;
grant select, insert on public.wallet_balances to authenticated;

drop policy if exists smartpay_own_balance on public.wallet_balances;
create policy smartpay_own_balance on public.wallet_balances for all to authenticated
using (user_id = (select auth.uid()) and exists (
  select 1 from public.profiles where user_id = (select auth.uid()) and is_active
))
with check (user_id = (select auth.uid()) and exists (
  select 1 from public.profiles where user_id = (select auth.uid()) and is_active
));

notify pgrst, 'reload schema';
commit;

select 'SmartPay đã sẵn sàng đồng bộ số dư ví' as ket_qua;
