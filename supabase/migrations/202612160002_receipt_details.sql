-- The purchase key belongs to the same wallet. A link may arrive before its purchase during paged sync.
begin;
alter table public.wallet_transactions
  add column if not exists notified_at bigint,
  add column if not exists refund_for text;
alter table public.wallet_transactions
  drop constraint if exists smartpay_receipt_details_check,
  add constraint smartpay_receipt_details_check check (
    (notified_at is null or notified_at > 0)
    and (refund_for is null or deleted or (
      movement_type = 'REFUND' and income is true and category is not null
      and record_key <> refund_for and length(refund_for) between 1 and 200
    ))
  );
notify pgrst, 'reload schema';
commit;
select 'SmartPay đã sẵn sàng đồng bộ giờ nhận và liên kết hoàn tiền' as status;
