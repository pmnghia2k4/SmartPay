// @vitest-environment jsdom
import { afterEach, beforeEach, expect, test, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import type { AuthChangeEvent, AuthError, User } from '@supabase/supabase-js'
import type { LogEntry } from '../src/api'
import App from '../src/App'

type AuthListener = (event: AuthChangeEvent, session: { user: Pick<User, 'id'> } | null) => void
type SignInResult = { error: Pick<AuthError, 'code'> | null }

const backend = vi.hoisted(() => {
  vi.stubEnv('VITE_SUPABASE_URL', 'https://example.test')
  vi.stubEnv('VITE_SUPABASE_PUBLISHABLE_KEY', 'sb_publishable_test')
  let notify: AuthListener = () => {}
  const auth = {
    onAuthStateChange(cb: AuthListener) {
      notify = cb
      cb('INITIAL_SESSION', null)
      return { data: { subscription: { unsubscribe: () => { notify = () => {} } } } }
    },
    signInWithPassword: vi.fn(async (): Promise<SignInResult> => {
      notify('SIGNED_IN', { user: { id: 'admin' } })
      return { error: null }
    }),
    signOut: vi.fn(async () => {
      notify('SIGNED_OUT', null)
      return { error: null }
    }),
    updateUser: vi.fn(async () => ({ error: null })),
  }
  return { auth, rpc: vi.fn() }
})
vi.mock('@supabase/supabase-js', () => ({ createClient: () => backend }))

const user = { user_id: 'member', display_name: 'Hà An', email: 'an@example.test', confirmed: true,
  is_active: true, is_admin: false, created_at: '2026-12-02T00:00:00Z', revision: '0' }
const me = { ...user, display_name: 'Chủ ứng dụng', user_id: 'admin', email: 'owner@example.test', is_admin: true }
const overview = {
  me, total: 2, active: 2, checked_at: '2026-12-15T02:56:00Z', recent: [user, me],
  tables: { profiles: true, wallet_transactions: true, wallet_budgets: true },
  daily: Array.from({ length: 30 }, (_, i) => ({
    day: '2026-11-' + String(i + 1).padStart(2, '0'), amount: i === 29 || i === 1 ? 1 : 0,
  })),
}
const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>('button', { name })
const click = (name: string | RegExp) => fireEvent.click(button(name))
const change = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })

beforeEach(() => {
  vi.clearAllMocks()
  vi.stubGlobal('scrollTo', vi.fn())
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true })))
  HTMLDialogElement.prototype.showModal = function () { this.open = true }
  HTMLDialogElement.prototype.close = function () { this.open = false }
  let member = user
  const events: LogEntry[] = []
  backend.rpc.mockImplementation(async (name, params) => {
    switch (name) {
      case 'smartpay_admin_overview': return { data: { ...overview, active: member.is_active ? 2 : 1, recent: [member, me] } }
      case 'smartpay_admin_users': {
        const items = [member, me].filter(u =>
          u.display_name.includes(params.p_query) && (params.p_status === 'all' || u.is_active === (params.p_status === 'active')))
        return { data: { total: items.length, items } }
      }
      case 'smartpay_admin_activity': return { data: { items: events, total: events.length } }
      case 'smartpay_admin_set_active':
        member = { ...user, is_active: params.p_active, revision: String(events.length + 1) }
        events.push({ id: events.length + 1, is_active: params.p_active, actor: me.email, target: user.email,
          changed_at: overview.checked_at, reason: params.p_reason })
        return { data: null }
      default: throw Error('Unexpected RPC ' + name)
    }
  })
})
afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

function login() {
  render(<App/>)
  change('Email', me.email)
  change('Mật khẩu', 'test-password')
  click('Đăng nhập')
}
async function dashboard() {
  login()
  await screen.findByRole('heading', { name: 'Tổng quan' })
}

test('rejects invalid credentials and never loads account data', async () => {
  backend.auth.signInWithPassword.mockResolvedValueOnce({ error: { code: 'invalid_credentials' } })
  login()
  expect((await screen.findByRole('alert')).textContent).toContain('Email hoặc mật khẩu chưa đúng')
  expect(backend.rpc).not.toHaveBeenCalled()
})

test('denial by PostgreSQL clears the session and hides the workspace', async () => {
  backend.rpc.mockResolvedValueOnce({ error: { code: '42501' } })
  login()
  expect((await screen.findByRole('alert')).textContent).toContain('chưa có quyền quản trị')
  expect(backend.auth.signOut).toHaveBeenCalledWith({ scope: 'local' })
  expect(screen.queryByRole('navigation')).toBeNull()
})

test('retries a failed connection, changes reporting period, protects admin and signs out', async () => {
  backend.rpc.mockRejectedValueOnce(new Error('offline'))
  login()
  await screen.findByRole('alert')
  click('Thử lại')
  await screen.findByText('1 tài khoản mới')
  change('Khoảng thời gian', '30')
  screen.getByText('2 tài khoản mới')
  fireEvent.click(within(screen.getByRole('main')).getByRole('button', { name: /Chủ ứng dụng/ }))
  screen.getByText('Tài khoản quản trị được bảo vệ')
  expect(screen.queryByRole('button', { name: 'Khóa tài khoản' })).toBeNull()
  click('Đóng')
  click('Đăng xuất')
  await screen.findByRole('heading', { name: 'Đăng nhập' })
})

test('searches, locks only with a reason, unlocks using the latest revision and checks the log', async () => {
  await dashboard()
  click(/Đang hoạt động/)
  await screen.findByText('2 tài khoản')
  expect(screen.getByLabelText<HTMLSelectElement>('Trạng thái').value).toBe('active')
  change('Tìm người dùng', ' Hà An ')
  await screen.findByText('1 tài khoản')
  expect(backend.rpc).toHaveBeenCalledWith('smartpay_admin_users', { p_status: 'active', p_page: 1, p_query: 'Hà An' })
  click(/Hà An/)
  click('Khóa tài khoản')
  change('Lý do khóa', '   ')
  expect(button('Xác nhận khóa').disabled).toBe(true)
  change('Lý do khóa', '  Kiểm tra điều khoản  ')
  click('Xác nhận khóa')
  await screen.findByText('Đã khóa an@example.test')
  await screen.findByText('Không tìm thấy tài khoản phù hợp.')
  expect(backend.rpc).toHaveBeenCalledWith('smartpay_admin_set_active', {
    p_user_id: 'member', p_active: false, p_reason: 'Kiểm tra điều khoản', p_revision: '0',
  })
  change('Trạng thái', 'locked')
  await screen.findByText('Hà An')
  click(/Hà An/)
  click('Mở khóa tài khoản')
  change('Lý do mở khóa', 'Đã xác minh')
  click('Xác nhận mở khóa')
  await screen.findByText('Đã mở khóa an@example.test')
  expect(backend.rpc).toHaveBeenCalledWith('smartpay_admin_set_active', {
    p_user_id: 'member', p_active: true, p_reason: 'Đã xác minh', p_revision: '1',
  })
  click('Nhật ký quản trị')
  await screen.findByText('Kiểm tra điều khoản')
  screen.getByText('Đã xác minh')
})

test('prevents a second submission if another admin already changed this account', async () => {
  await dashboard()
  click(/Hà An/)
  click('Khóa tài khoản')
  change('Lý do khóa', 'Kiểm tra')
  backend.rpc.mockResolvedValueOnce({ error: { code: '40001' } })
  click('Xác nhận khóa')
  expect((await screen.findByRole('alert')).textContent).toContain('đã thay đổi')
  expect(screen.queryByRole('button', { name: 'Xác nhận khóa' })).toBeNull()
  click('Tải lại danh sách')
  await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
})

test('reads service health and saves the profile display name', async () => {
  await dashboard()
  click('Hệ thống')
  await waitFor(() => expect(screen.getAllByText('Đã kết nối')).toHaveLength(2))
  expect(screen.getAllByText('Đã bật')).toHaveLength(3)
  click('Cài đặt')
  change('Tên hiển thị trên SmartPay', 'Quản trị mới')
  click('Lưu thay đổi')
  await screen.findByText('Đã cập nhật tên hiển thị.')
  expect(backend.auth.updateUser).toHaveBeenCalledWith({ data: { display_name: 'Quản trị mới' } })
})
