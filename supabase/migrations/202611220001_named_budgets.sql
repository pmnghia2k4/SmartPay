begin;

-- The Android client uses the same category key on a budget and its expenses.
create or replace function public.smartpay_valid_category(category_key text)
returns boolean language sql immutable strict set search_path = '' as $$
  select category_key in ('FOOD','SHOPPING','TRANSPORT','HOUSING','OTHER') or (
    left(category_key, 7) = 'CUSTOM_'
    and char_length(substr(category_key, 8)) between 1 and 40
    and substr(category_key, 8) = btrim(substr(category_key, 8))
    and category_key !~ '[[:cntrl:]]'
    and strpos(category_key, '  ') = 0
    and lower(substr(category_key, 8)) not in ('ăn uống','mua sắm','di chuyển','nhà ở','khác')
  );
$$;
revoke all on function public.smartpay_valid_category(text) from public, anon;
grant execute on function public.smartpay_valid_category(text) to authenticated, service_role;

alter table public.wallet_transactions
  drop constraint if exists wallet_transactions_category_check,
  add constraint wallet_transactions_category_check
    check (category is null or public.smartpay_valid_category(category));

alter table public.wallet_budgets
  drop constraint if exists wallet_budgets_record_key_check,
  add constraint wallet_budgets_record_key_check
    check (left(record_key, 8) ~ '^[0-9]{4}-(0[1-9]|1[0-2])/$'
      and public.smartpay_valid_category(substr(record_key, 9)));

commit;
