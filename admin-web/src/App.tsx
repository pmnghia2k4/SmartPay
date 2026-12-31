import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { ArrowRight, Eye, EyeOff, LoaderCircle, LockKeyhole, Mail, ShieldCheck } from 'lucide-react'
import { adminApi, client, errorText, type Overview } from './api'
import { Brand } from './components'
import Workspace from './Workspace'
import wallet from './assets/wallet.png'

function Login({ busy, onLogin, error }: {
  busy: boolean; onLogin: (email: string, password: string) => void; error: string
}) {
  const [visible, setVisible] = useState(false)
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    onLogin(String(data.get('email')).trim(), String(data.get('password')))
  }
  return (
    <main className="sign-in">
      <section className="sign-in-content">
        <Brand />
        <form onSubmit={submit} className="sign-in-form">
          <h1>Đăng nhập</h1>
          <p>Dùng email và mật khẩu của tài khoản SmartPay.</p>
          <label htmlFor="email">Email</label>
          <div className="field">
            <Mail size={19} />
            <input name="email" id="email" type="email" placeholder="Nhập địa chỉ email" autoComplete="username" required />
          </div>
          <label htmlFor="password">Mật khẩu</label>
          <div className="field">
            <LockKeyhole size={19} />
            <input name="password" id="password" type={visible ? 'text' : 'password'} placeholder="Nhập mật khẩu"
              autoComplete="current-password" required />
            <button type="button" className="icon-button" aria-label={visible ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
              onClick={() => setVisible(!visible)}>{visible ? <EyeOff size={20}/> : <Eye size={20}/>}</button>
          </div>
          {error && <p className="error-box" role="alert">{error}</p>}
          <button type="submit" className="primary w-full" disabled={busy || !client}>
            {busy ? <><LoaderCircle className="animate-spin" size={19}/> Đang xác thực…</> : <>Đăng nhập <ArrowRight size={19}/></>}
          </button>
        </form>
        <div className="login-footer"><ShieldCheck size={17}/> Chỉ dành cho quản trị viên SmartPay</div>
      </section>
      <div className="login-art"><img src={wallet} alt="" fetchPriority="high" /></div>
    </main>
  )
}

export default function App() {
  const [userId, setUserId] = useState<string | null>(null)
  const [busy, setBusy] = useState(Boolean(client))
  const [error, setError] = useState(client ? '' : 'Thiếu cấu hình Supabase trong tệp .env.local.')
  const [overview, setOverview] = useState<Overview | null>(null)
  const [refreshing, setRefreshing] = useState(false)
  const [loadError, setLoadError] = useState('')
  const [version, setVersion] = useState(0)
  const refresh = useCallback(() => {
    setRefreshing(true)
    setVersion(v => v + 1)
  }, [])

  const logout = useCallback(async (message = '') => {
    setOverview(null)
    setUserId(null)
    setLoadError('')
    setRefreshing(false)
    setError(message)
    setBusy(true)
    try {
      const result = await client?.auth.signOut({ scope: 'local' })
      if (result?.error) throw result.error
    } catch {
      setError(message || 'Đã xóa phiên trên máy này. Máy chủ chưa xác nhận đăng xuất.')
    } finally {
      sessionStorage.removeItem('smartpay-admin-session')
      setBusy(false)
    }
  }, [])

  useEffect(() => {
    if (!client) return
    const { data } = client.auth.onAuthStateChange((event, session) => {
      setUserId(session?.user.id ?? null)
      if (!session) {
        setOverview(null)
        setLoadError('')
        setBusy(false)
      } else if (event === 'TOKEN_REFRESHED') {
        refresh()
      }
    })
    return () => data.subscription.unsubscribe()
  }, [refresh])

  useEffect(() => {
    if (!userId) return
    let current = true
    adminApi.overview().then(data => {
      if (!current) return
      if (data.me.user_id !== userId || !data.me.is_admin || !data.me.is_active) {
        void logout('Tài khoản không có quyền quản trị.')
        return
      }
      setOverview(data)
      setLoadError('')
      setBusy(false)
    }).catch(reason => {
      if (!current) return
      if (['42501', 'PGRST301', 'PGRST303'].includes(reason.code)) {
        void logout(errorText(reason))
      } else {
        setLoadError(errorText(reason))
        setBusy(false)
      }
    }).finally(() => {
      if (current) setRefreshing(false)
    })
    return () => { current = false }
  }, [userId, version, logout])

  useEffect(() => {
    if (!userId) return
    window.addEventListener('focus', refresh)
    return () => window.removeEventListener('focus', refresh)
  }, [userId, refresh])

  async function login(email: string, password: string) {
    if (busy || !client) return
    setError('')
    setBusy(true)
    try {
      const { error: signInError } = await client.auth.signInWithPassword({ email, password })
      if (signInError) throw signInError
    } catch (reason) {
      setError(errorText(reason))
      setBusy(false)
    }
  }

  if (userId && (!overview || overview.me.user_id !== userId)) return (
    <main className="grid min-h-dvh place-items-center p-6">
      <section className="panel max-w-md space-y-6"><Brand/>
        {loadError ? <p role="alert">{loadError}</p> : <p role="status">Đang kiểm tra quyền quản trị…</p>}
        <div className="flex gap-3">
          {loadError && <button className="primary" disabled={refreshing} onClick={refresh}>Thử lại</button>}
          <button className="secondary" onClick={() => void logout()}>Đăng xuất</button>
        </div>
      </section>
    </main>
  )
  if (!overview || overview.me.user_id !== userId) return <Login busy={busy} error={error} onLogin={login}/>
  return <Workspace key={userId} overview={overview} onRefresh={refresh} onLogout={logout}
    refreshing={refreshing} loadError={loadError} version={version}/>
}
