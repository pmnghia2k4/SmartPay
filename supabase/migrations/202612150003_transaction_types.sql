-- Additive migration. Old transactions keep their existing income/expense direction.
begin;
alter table public.wallet_transactions
  add column if not exists movement_type text not null default 'NORMAL',
  add column if not exists transfer_id text,
  add column if not exists transfer_fee bigint not null default 0;

alter table public.wallet_transactions
  drop constraint if exists smartpay_movement_check,
  add constraint smartpay_movement_check check (
    movement_type in ('NORMAL','INTERNAL','REFUND','FEE')
    and (transfer_id is null or (movement_type = 'INTERNAL' and
      transfer_id ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'))
    and (transfer_fee = 0 or (transfer_id is not null and income is false and
      transfer_fee > 0 and transfer_fee < amount))
    and (deleted or ((movement_type <> 'REFUND' or income is true)
                 and (movement_type <> 'FEE' or income is false)))
  );
notify pgrst, 'reload schema';
commit;
select 'SmartPay đã sẵn sàng đồng bộ loại giao dịch' as status;
