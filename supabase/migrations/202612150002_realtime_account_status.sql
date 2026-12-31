-- Notify signed-in devices about changes to their own profile. Keep the existing RLS policies.
begin;
do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'profiles'
  ) then
    alter publication supabase_realtime add table public.profiles;
  end if;
end;
$$;
commit;
select 'SmartPay Realtime đã sẵn sàng' as result
from pg_publication_tables
where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'profiles';
