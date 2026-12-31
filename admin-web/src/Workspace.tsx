import { useCallback, useEffect, useState, type ReactNode } from 'react'
import {
  Activity, ArrowUpRight, Check, ChevronRight, Database, History, LayoutDashboard, LogOut, Menu, MonitorCheck, RefreshCw,
  Search, Settings2, ShieldCheck, UserCheck, UserRoundPlus, Users, UserX, X,
} from 'lucide-react'
import { adminApi, checkAuthService, client, errorText, type Account, type Overview, type Page, type Status } from './api'
import { AccountDetails, Badge, Brand, Identity, Pages, People } from './components'
import { dateText } from './format'

const sections = {
  overview: { title: 'Tổng quan', icon: LayoutDashboard },
  users: { title: 'Người dùng', icon: Users },
  activity: { title: 'Nhật ký quản trị', icon: History },
  system: { title: 'Hệ thống', icon: MonitorCheck },
  settings: { title: 'Cài đặt', icon: Settings2 },
}
type Section = keyof typeof sections
type ListProps = { version: number; refresh: () => void }
type PickAccount = (user: Account) => void

export default function Workspace({ overview, onLogout, version, onRefresh, refreshing, loadError }: {
  overview: Overview; onLogout: (message?: string) => void; version: number
  onRefresh: () => void; refreshing: boolean; loadError: string
}) {
  const [section, setSection] = useState<Section>('overview')
  const [showMenu, setShowMenu] = useState(false)
  const [filter, setFilter] = useState<Status>('all')
  const [selected, setSelected] = useState<Account | null>(null)
  const [message, setMessage] = useState('')
  const navigate = (next: Section, status: Status = 'all') => {
    setSection(next)
    setFilter(status)
    setShowMenu(false)
    window.scrollTo(0, 0)
  }
  useEffect(() => {
    if (!message) return
    const timer = setTimeout(() => setMessage(''), 4000)
    return () => clearTimeout(timer)
  }, [message])
  useEffect(() => {
    if (!showMenu) return
    const close = (e: KeyboardEvent) => { if (e.key === 'Escape') setShowMenu(false) }
    document.addEventListener('keydown', close)
    return () => document.removeEventListener('keydown', close)
  }, [showMenu])
  return (
    <div className="workspace">
      {showMenu && <button className="menu-backdrop" aria-label="Đóng menu" onClick={() => setShowMenu(false)}/>}
      <aside className={showMenu ? 'sidebar open' : 'sidebar'}>
        <div className="flex items-center justify-between"><Brand/>
          <button className="icon-button mobile-only" aria-label="Đóng điều hướng" onClick={() => setShowMenu(false)}><X size={20}/></button>
        </div>
        <nav aria-label="Điều hướng quản trị">
          {(Object.keys(sections) as Section[]).map(id => {
            const { icon: Icon, title } = sections[id]
            return <button key={id} aria-current={section === id ? 'page' : undefined} onClick={() => navigate(id)}>
              <Icon size={19}/>{title}
            </button>
          })}
        </nav>
        <div className="sidebar-account">
          <button className="block w-full text-left" onClick={() => navigate('settings')}><Identity user={overview.me}/></button>
          <button className="sign-out" onClick={() => onLogout()}><LogOut size={17}/> Đăng xuất</button>
        </div>
      </aside>
      <main className="workspace-content">
        <header className="page-head">
          <button className="icon-button mobile-only" aria-label="Mở menu" onClick={() => setShowMenu(true)}><Menu size={23}/></button>
          <h1>{sections[section].title}</h1>
          <button onClick={onRefresh} className="secondary" disabled={refreshing} aria-label="Làm mới">
            <RefreshCw className={refreshing ? 'animate-spin' : ''} size={16}/><span>Làm mới</span>
          </button>
        </header>
        {loadError && <p className="error-box" role="alert">{loadError} Dữ liệu đang hiển thị có thể đã cũ.</p>}
        {section === 'overview' && <Dashboard data={overview} onSelect={setSelected} onUsers={status => navigate('users', status)}/>}
        {section === 'users' && <Directory initialFilter={filter} onSelect={setSelected} version={version} refresh={onRefresh}/>}
        {section === 'activity' && <AuditLog version={version} refresh={onRefresh}/>}
        {section === 'system' && <SystemPanel key={version} overview={overview} loadError={loadError} refreshing={refreshing}/>}
        {section === 'settings' && <Settings me={overview.me} onRefresh={onRefresh} onLogout={onLogout}/>}
      </main>
      {selected && <AccountDetails user={selected} onRefresh={onRefresh} onClose={() => setSelected(null)}
        onSaved={text => { setMessage(text); setSelected(null); onRefresh() }}/>}
      {message && <div className="toast" role="status"><Check size={18}/>{message}</div>}
    </div>
  )
}

function Dashboard({ data, onSelect, onUsers }: { data: Overview; onSelect: PickAccount; onUsers: (s: Status) => void }) {
  const [range, setRange] = useState(7)
  const days = data.daily.slice(-range)
  const peak = Math.max(1, ...days.map(d => d.amount))
  const stats = [
    { label: 'Tổng người dùng', value: data.total, icon: Users, tone: 'purple', status: 'all' },
    { label: 'Đang hoạt động', value: data.active, icon: UserCheck, tone: 'green', status: 'active' },
    { label: 'Tạm khóa', value: data.total - data.active, icon: UserX, tone: 'rose', status: 'locked' },
  ] as const
  return <>
    <div className="stats">
      {stats.map(({ label, value, icon: Icon, tone, status }) =>
        <button className="panel stat" key={status} onClick={() => onUsers(status)}>
          <span className={'tile ' + tone}><Icon size={22}/></span>
          <span><span className="muted">{label}</span><strong>{value.toLocaleString('vi-VN')}</strong></span>
          <ArrowUpRight size={17}/>
        </button>)}
    </div>
    <section className="panel">
      <div className="section-head">
        <h2>Đăng ký mới</h2>
        <select aria-label="Khoảng thời gian" value={range} onChange={e => setRange(Number(e.target.value))}>
          <option value="7">7 ngày qua</option><option value="30">30 ngày qua</option>
        </select>
      </div>
      <p className="chart-total"><UserRoundPlus size={17}/>{days.reduce((sum, day) => sum + day.amount, 0)} tài khoản mới</p>
      <div className={range === 30 ? 'chart chart-month' : 'chart'}>
        {days.map(({ day, amount }, i) => {
          const label = dateText(day).split('/').slice(0, 2).join('/')
          return <div key={day} className="bar-column" tabIndex={0} aria-label={label + ', ' + amount + ' lượt đăng ký'}>
            <div className="bar" style={{ height: Math.max(1, amount / peak * 95) + '%' }}>
              <span>{range === 7 ? amount : label + ' · ' + amount}</span>
            </div>
            <small>{(range === 7 || i % 6 === 0 || i === range - 1) && label}</small>
          </div>
        })}
      </div>
    </section>
    <section className="panel">
      <div className="section-head"><h2>Người dùng mới nhất</h2>
        <button className="link" onClick={() => onUsers('all')}>Xem tất cả <ChevronRight size={16}/></button>
      </div>
      <People accounts={data.recent} onSelect={onSelect}/>
    </section>
  </>
}

function DataPage<T>({ version, refresh, page, onPage, load, children }: ListProps & {
  page: number; onPage: (page: number) => void; load: () => Promise<Page<T>>
  children: (result: Page<T>) => ReactNode
}) {
  const [result, setResult] = useState<Page<T> | null>(null)
  const [error, setError] = useState('')
  useEffect(() => {
    let current = true
    load().then(data => {
      if (!current) return
      const last = Math.max(1, Math.ceil(data.total / 10))
      if (page > last) onPage(last)
      else setResult(data)
    }).catch(e => { if (current) setError(errorText(e)) })
    return () => { current = false }
  }, [version, page, load, onPage])
  if (error) return <div className="error-box" role="alert">{error} <button className="link" onClick={refresh}>Thử lại</button></div>
  if (!result) return <p className="empty" role="status">Đang tải…</p>
  return <>{children(result)}<Pages page={page} total={result.total} onPage={onPage}/></>
}

function Directory({ initialFilter, onSelect, ...list }: ListProps & { initialFilter: Status; onSelect: PickAccount }) {
  const [term, setTerm] = useState('')
  const [query, setQuery] = useState('')
  const [status, setStatus] = useState(initialFilter)
  const [page, setPage] = useState(1)
  useEffect(() => {
    const timer = setTimeout(() => {
      if (query !== term.trim()) { setQuery(term.trim()); setPage(1) }
    }, 300)
    return () => clearTimeout(timer)
  }, [term, query])
  const load = useCallback(() => adminApi.users(query, status, page), [query, status, page])
  return <section className="panel">
    <div className="filters">
      <div className="field"><Search size={18}/>
        <input type="search" maxLength={150} aria-label="Tìm người dùng" placeholder="Tìm tên, email hoặc mã người dùng"
          value={term} onChange={e => setTerm(e.target.value)}/>
      </div>
      <select aria-label="Trạng thái" value={status} onChange={e => { setStatus(e.target.value as Status); setPage(1) }}>
        <option value="all">Tất cả trạng thái</option><option value="active">Hoạt động</option><option value="locked">Đã khóa</option>
      </select>
    </div>
    <DataPage key={JSON.stringify([query, status, page, list.version])} {...list} load={load} page={page} onPage={setPage}>
      {data => <><p className="muted mt-5">{data.total} tài khoản</p><People accounts={data.items} onSelect={onSelect}/></>}
    </DataPage>
  </section>
}

function AuditLog(list: ListProps) {
  const [page, setPage] = useState(1)
  const load = useCallback(() => adminApi.activity(page), [page])
  return <section className="panel">
    <h2>Lịch sử khóa và mở khóa</h2>
    <DataPage key={page + '-' + list.version} {...list} page={page} onPage={setPage} load={load}>
      {data => data.items.length === 0 ? <p className="empty">Chưa có thay đổi trạng thái tài khoản.</p> :
        data.items.map(entry => <article className="event" key={entry.id}>
          <div className="flex flex-wrap items-center gap-3">
            <Badge ok={entry.is_active}>{entry.is_active ? 'Mở khóa' : 'Khóa'}</Badge>
            <strong>{entry.target}</strong><time>{dateText(entry.changed_at, true)}</time>
          </div>
          <p>{entry.reason}</p>
          <small>Thực hiện bởi {entry.actor}</small>
        </article>)}
    </DataPage>
  </section>
}

function SystemPanel({ overview, refreshing, loadError }: { overview: Overview; refreshing: boolean; loadError: string }) {
  const [auth, setAuth] = useState<boolean | null>(null)
  useEffect(() => {
    const controller = new AbortController()
    const timer = setTimeout(() => controller.abort(), 10000)
    let current = true
    checkAuthService(controller.signal)
      .then(ok => { if (current) setAuth(ok) })
      .catch(() => { if (current) setAuth(false) })
      .finally(() => clearTimeout(timer))
    return () => { current = false; clearTimeout(timer); controller.abort() }
  }, [])
  const tables = [
    ['profiles', 'Hồ sơ người dùng'], ['wallet_transactions', 'Giao dịch'], ['wallet_budgets', 'Ngân sách'],
  ]
  return <>
    <section className="panel">
      <h2 className="flex items-center gap-2"><Activity size={20}/> Kết nối dịch vụ</h2>
      <div className="check-row">Supabase Auth
        {auth === null ? 'Đang kiểm tra…' : <Badge ok={auth}>{auth ? 'Đã kết nối' : 'Lỗi kết nối'}</Badge>}
      </div>
      <div className="check-row">API quản trị và PostgreSQL
        {refreshing ? 'Đang kiểm tra…' : <Badge ok={!loadError}>{loadError ? 'Lỗi kết nối' : 'Đã kết nối'}</Badge>}
      </div>
      <p className="muted mt-3">Lần phản hồi gần nhất từ máy chủ lúc {dateText(overview.checked_at, true)}</p>
    </section>
    <section className="panel">
      <h2 className="flex items-center gap-2"><Database size={20}/> Phân quyền dữ liệu theo hàng (RLS)</h2>
      {tables.map(([table, label]) => <div className="check-row" key={table}>
        <div>{label}<small>{table}</small></div>
        <Badge ok={overview.tables[table] === true}>{overview.tables[table] === undefined ? 'Thiếu bảng' :
          overview.tables[table] ? 'Đã bật' : 'Đang tắt'}</Badge>
      </div>)}
    </section>
  </>
}

function Settings({ me, onRefresh, onLogout }: { me: Account; onRefresh: () => void; onLogout: () => void }) {
  const [name, setName] = useState(me.display_name)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  async function save() {
    if (!client || busy || !name.trim()) return
    setBusy(true)
    setNotice('')
    setError('')
    try {
      const { error: updateError } = await client.auth.updateUser({ data: { display_name: name.trim() } })
      if (updateError) throw updateError
      setNotice('Đã cập nhật tên hiển thị.')
      setName(name.trim())
      onRefresh()
    } catch (e) { setError(errorText(e)) }
    finally { setBusy(false) }
  }
  return <section className="panel max-w-2xl">
    <h2 className="mb-6">Tài khoản quản trị</h2>
    <Identity user={me}/>
    <div className="mt-4 mb-7 flex gap-2 text-sm text-violet-700"><ShieldCheck size={18}/>Quản trị viên</div>
    <form onSubmit={e => { e.preventDefault(); void save() }}>
      <label htmlFor="name">Tên hiển thị trên SmartPay</label>
      <div className="field"><input id="name" maxLength={60} value={name} disabled={busy} onChange={e => {
        setName(e.target.value); setNotice('')
      }}/></div>
      {error && <p role="alert" className="error-box">{error}</p>}
      {notice && <p role="status" className="mt-3 text-sm text-emerald-700">{notice}</p>}
      <div className="mt-6 flex flex-wrap gap-3">
        <button className="primary" disabled={busy || !name.trim() || name.trim() === me.display_name}>{busy ? 'Đang lưu…' : 'Lưu thay đổi'}</button>
        <button type="button" className="secondary" disabled={busy} onClick={() => onLogout()}>Đăng xuất</button>
      </div>
    </form>
  </section>
}
