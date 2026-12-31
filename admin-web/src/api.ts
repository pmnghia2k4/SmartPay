import { createClient } from '@supabase/supabase-js'

const url = import.meta.env.VITE_SUPABASE_URL
const key = import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY

export const client = url && key?.startsWith('sb_publishable_') ? createClient(url, key, {
  auth: { storage: sessionStorage, storageKey: 'smartpay-admin-session', detectSessionInUrl: false },
}) : null

export interface Account {
  user_id: string
  display_name: string
  email: string | null
  created_at: string
  last_sign_in_at: string | null
  confirmed: boolean
  is_active: boolean
  is_admin: boolean
  revision: string
}

export interface LogEntry {
  id: number
  changed_at: string
  target: string
  actor: string
  reason: string
  is_active: boolean
}

export interface Overview {
  me: Account
  total: number
  active: number
  daily: { day: string; amount: number }[]
  recent: Account[]
  checked_at: string
  tables: Record<string, boolean>
}

export interface Page<T> { items: T[]; total: number }
export type Status = 'all' | 'active' | 'locked'

export function errorText(error: unknown): string {
  const code = (error as { code?: string })?.code
  switch (code) {
    case 'invalid_credentials': return 'Email hoặc mật khẩu chưa đúng.'
    case 'email_not_confirmed': return 'Hãy xác nhận email đăng ký SmartPay trước khi đăng nhập.'
    case 'over_request_rate_limit': return 'Bạn đã thử nhiều lần. Vui lòng chờ một lát rồi thử lại.'
    case '42501': return 'Tài khoản này chưa có quyền quản trị hoặc đã bị tạm khóa.'
    case 'PGRST202': return 'Dự án Supabase chưa cài đặt các chức năng quản trị SmartPay.'
    case 'PGRST301':
    case 'PGRST303': return 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.'
    case 'P0002':
    case '40001': return 'Trạng thái tài khoản đã thay đổi. Hãy tải lại danh sách trước khi thao tác.'
    case '22023': return 'Kiểm tra lại nội dung đã nhập.'
    default: return 'Chưa kết nối được với máy chủ. Kiểm tra kết nối mạng và thử lại.'
  }
}

async function call<T>(name: string, params: Record<string, unknown> = {}): Promise<T> {
  if (!client) throw new Error('Missing Supabase configuration')
  const { data, error } = await client.rpc('smartpay_admin_' + name, params)
  if (error) throw error
  return data as T
}

export const adminApi = {
  overview: () => call<Overview>('overview'),
  users: (query: string, status: Status, page: number) =>
    call<Page<Account>>('users', { p_query: query, p_status: status, p_page: page }),
  activity: (page: number) => call<Page<LogEntry>>('activity', { p_page: page }),
  setActive: (account: Account, reason: string) => call<void>('set_active', {
    p_user_id: account.user_id, p_active: !account.is_active, p_reason: reason.trim(), p_revision: account.revision,
  }),
}

export async function checkAuthService(signal: AbortSignal): Promise<boolean> {
  const response = await fetch(url + '/auth/v1/health', { signal, cache: 'no-store', headers: { apikey: key } })
  return response.ok
}
