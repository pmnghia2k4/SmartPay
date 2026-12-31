import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { test, before, after } from 'node:test'
import { PGlite } from '@electric-sql/pglite'

const pg = new PGlite()
const adminId = '10000000-0000-4000-8000-000000000001'
const userId = '10000000-0000-4000-8000-000000000002'
const sql = async (statement, args) => (await pg.query(statement, args)).rows
const rpc = async (statement, args) => (await sql('select public.smartpay_admin_' + statement + ' as result', args))[0].result
const switchUser = async id => {
  await sql("select set_config('request.jwt.claim.sub', $1, false)", [id])
}
const change = (id, active, reason, revision) => rpc('set_active($1,$2,$3,$4)', [id, active, reason, revision])
const denied = { code: '42501' }

before(async () => {
  // Minimal Supabase Auth contract for exercising PostgreSQL roles, grants and wallet policies.
  await pg.exec(`
    create role anon;
    create role authenticated;
    create role service_role;
    create publication supabase_realtime;
    create schema auth;
    create table auth.users(id uuid primary key, email text, created_at timestamptz default now(),
      last_sign_in_at timestamptz, email_confirmed_at timestamptz, raw_user_meta_data jsonb);
    create function auth.uid() returns uuid language sql stable as
      $$select nullif(current_setting('request.jwt.claim.sub', true), '')::uuid$$;
    grant usage on schema auth to authenticated, anon;
  `)
  for (const file of ['202611210001_smartpay_wallet', '202611220001_named_budgets', '202612150001_admin',
    '202612150001_admin', '202612150002_realtime_account_status', '202612150002_realtime_account_status',
    '202612150003_transaction_types', '202612150003_transaction_types',
    '202612160001_wallet_balances', '202612160001_wallet_balances',
    '202612160002_receipt_details', '202612160002_receipt_details']) {
    await pg.exec(await readFile(new URL('../../supabase/migrations/' + file + '.sql', import.meta.url), 'utf8'))
  }
  await pg.exec(`
    insert into auth.users(id, email, email_confirmed_at, raw_user_meta_data) values
      ('${adminId}', 'owner@example.test', now(), '{"display_name":"Quản trị"}'),
      ('${userId}', 'tester@example.test', now(), '{"display_name":"Hà An", "role":"admin"}');
    insert into smartpay_private.administrators(user_id) values ('${adminId}');
    insert into public.wallet_budgets values ('${userId}','2026-12/FOOD','000000000000001-'||repeat('a',36),100);
  `)
})
after(() => pg.close())

test('balance history is append-only, retry-safe, private to an active owner and accepts zero', async () => {
  await sql('begin')
  const insert = `insert into public.wallet_balances(user_id,record_key,amount,net_at_save,previous_balance)
    values ($1, '001795000000001-10000000-0000-4000-8000-000000000001', $2, -12000, null)
    on conflict (user_id,record_key) do nothing`
  const reject = async (query, args, error = denied) => {
    await sql('savepoint invalid')
    await assert.rejects(sql(query, args), error)
    await sql('rollback to invalid')
  }
  try {
    await sql('set local role authenticated')
    await switchUser(userId)
    await reject(insert, [adminId, 10])
    await reject(insert, [userId, -1], {code: '23514'})
    await sql(insert, [userId, 0])
    await sql(insert, [userId, 900])
    assert.deepEqual(await sql('select amount from wallet_balances'), [{amount:0}])
    await reject('update wallet_balances set amount=50')
    await reject('delete from wallet_balances')
    await switchUser(adminId)
    assert.deepEqual(await sql('select * from wallet_balances'), [])
    await sql('reset role')
    await sql('update profiles set is_active=false where user_id=$1', [userId])
    await sql('set local role authenticated')
    await switchUser(userId)
    assert.deepEqual(await sql('select * from wallet_balances'), [])
    await reject(insert, [userId, 50])
    await sql('set local role anon')
    await reject('select * from wallet_balances')
  } finally { await sql('rollback') }
})

test('receipt details stay private and refund links require a categorized refund', async () => {
  const insert = `insert into public.wallet_transactions
    (user_id,record_key,version,deleted,title,amount,date,income,review,source,movement_type,notified_at,refund_for,category)
    values ($1,'r','000000000000002-'||repeat('a',36),false,'return',80000,current_date,true,false,'test',$2,$3,$4,$5)`
  await sql('begin')
  try {
    await sql('set local role authenticated')
    await switchUser(userId)
    for (const values of [['NORMAL',1,'order','FOOD'], ['REFUND',0,'order','FOOD'],
      ['REFUND',1,'r','FOOD'], ['REFUND',1,'order',null]]) {
      await sql('savepoint invalid')
      await assert.rejects(sql(insert,[userId,...values]), {code:'23514'})
      await sql('rollback to invalid')
    }
    await sql(insert, [userId,'REFUND',1797315000000,'order','SHOPPING'])
    const select = "select notified_at,refund_for from public.wallet_transactions where record_key='r'"
    assert.deepEqual(await sql(select), [{notified_at:1797315000000,refund_for:'order'}])
    await switchUser(adminId)
    assert.deepEqual(await sql(select), [])
  } finally { await sql('rollback') }
})

test('wallet movement migration keeps old rows valid and rejects invalid fees and directions', async () => {
  const insert = `insert into public.wallet_transactions
    (user_id, record_key, version, deleted, title, amount, date, income, review, source, movement_type, transfer_id, transfer_fee)
    values ($1,$2,'000000000000002-'||repeat('a',36),false,'example',1000,current_date,$3,false,'test',$4,$5,$6)`
  await sql('begin')
  try {
    await sql('set local role authenticated')
    await switchUser(userId)
    await sql(insert, [userId, 'a', false, 'INTERNAL', adminId, 10])
    await sql(insert, [userId, 'b', true, 'REFUND', null, 0])
    await sql(insert, [userId, 'c', false, 'FEE', null, 0])
    await sql(`insert into public.wallet_transactions (user_id,record_key,version,deleted)
      values ($1,'old','000000000000001-'||repeat('b',36),true)`, [userId])
    assert.equal((await sql("select movement_type from public.wallet_transactions where record_key='old'"))[0].movement_type,'NORMAL')
    for (const args of [[false,'REFUND',null,0], [true,'FEE',null,0], [false,'INTERNAL',adminId,1000], [false,'NORMAL',null,5]]) {
      await sql('savepoint invalid')
      await assert.rejects(sql(insert, [userId,'invalid',...args]), {code:'23514'})
      await sql('rollback to invalid')
    }
  } finally { await sql('rollback') }
})

test('Realtime publishes only the profile, with each user able to read only their own status', async () => {
  const published = await sql("select tablename from pg_publication_tables where pubname='supabase_realtime'")
  assert.deepEqual(published, [{ tablename: 'profiles' }])
  await pg.exec('set role authenticated')
  await switchUser(userId)
  assert.deepEqual(await sql('select user_id from public.profiles'), [{ user_id: userId }])
  await pg.exec('reset role')
})

test('anonymous and ordinary users cannot administer accounts, even with edited metadata', async () => {
  await pg.exec('set role anon')
  await assert.rejects(rpc('overview()'), denied)
  await pg.exec('set role authenticated')
  await switchUser(userId)
  for (const action of ['overview()', 'users()', 'activity()']) await assert.rejects(rpc(action), denied)
  await assert.rejects(change(adminId, false, 'fake', '0'), denied)
  await assert.rejects(sql('select * from smartpay_private.administrators'), denied)
  await assert.rejects(sql('update public.profiles set is_active = true'), denied)
  assert.equal((await sql('select * from public.wallet_budgets')).length, 1)
})

test('admin can inspect directory, but has no direct access to another user’s wallet', async () => {
  await pg.exec('set role authenticated')
  await switchUser(adminId)
  const overview = await rpc('overview()')
  assert.equal(overview.total, 2)
  assert.equal(overview.active, 2)
  assert.equal(overview.daily.length, 30)
  assert.equal(overview.daily.at(-1).amount, 2)
  assert.equal(overview.me.is_admin, true)
  assert.equal(overview.tables.wallet_transactions, true)
  const users = await rpc("users('hà an', 'active', 1)")
  assert.equal(users.total, 1)
  assert.equal(users.items[0].email, 'tester@example.test')
  assert.equal((await rpc("users('', 'active', 2)")).items.length, 0)
  assert.deepEqual(await sql('select * from public.wallet_budgets'), [])
})

test('lock, audit, stale retries, wallet RLS and reactivation', async () => {
  await pg.exec('set role authenticated')
  await switchUser(adminId)
  await assert.rejects(change(adminId, false, 'self', '0'), denied)
  await assert.rejects(change(userId, false, '  ', '0'), { code: '22023' })
  await change(userId, false, '  Vi phạm điều khoản  ', '0')
  await assert.rejects(change(userId, false, 'duplicate', '0'), { code: '40001' })
  const result = await rpc("users('', 'locked', 1)")
  assert.equal(result.total, 1)
  assert.equal((await rpc('activity()')).items[0].reason, 'Vi phạm điều khoản')
  await switchUser(userId)
  assert.equal((await sql('select is_active from public.profiles'))[0].is_active, false)
  assert.deepEqual(await sql('select * from public.wallet_budgets'), [])
  await switchUser(adminId)
  await change(userId, true, 'Đã xác minh', result.items[0].revision)
  await assert.rejects(change(userId, false, 'stale', '0'), { code: '40001' })
  const history = await rpc('activity()')
  assert.equal(history.total, 2)
  assert.equal(history.items[0].is_active, true)
  await switchUser(userId)
  assert.equal((await sql('select * from public.wallet_budgets')).length, 1)
})

test('a disabled administrator loses access even with a still valid session', async () => {
  await pg.exec(`reset role; update public.profiles set is_active=false where user_id='${adminId}'; set role authenticated`)
  await switchUser(adminId)
  await assert.rejects(rpc('overview()'), denied)
  await assert.rejects(change(userId, false, 'inactive admin', '2'), denied)
})
