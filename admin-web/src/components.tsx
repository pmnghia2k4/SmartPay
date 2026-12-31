import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { ArrowLeft, ArrowRight, ChevronRight, LockKeyhole, LockKeyholeOpen, ShieldCheck, Wallet, X } from 'lucide-react'
import { adminApi, errorText, type Account } from './api'
import { dateText } from './format'

export function Brand() {
  return <div className="brand">
    <span className="brand-mark"><Wallet size={24} strokeWidth={2.1}/></span>
    <span>SmartPay</span><span className="brand-separator"/> <span className="brand-admin">Admin</span>
  </div>
}

export function Identity({ user }: { user: Account }) {
  const words = user.display_name.split(/[\s._-]+/).filter(Boolean)
  const initials = [words[0]?.[0], words.length > 1 ? words.at(-1)?.[0] : ''].join('').toUpperCase()
  return <div className="identity">
    <span aria-hidden="true" className="avatar">{initials || 'S'}</span>
    <div className="min-w-0"><strong>{user.display_name}</strong><span>{user.email || 'Chưa có email'}</span></div>
  </div>
}

export function Badge({ ok, children }: { ok: boolean; children: ReactNode }) {
  return <span className={'badge ' + (ok ? 'positive' : 'negative')}><i/>{children}</span>
}

export function People({ accounts, onSelect }: { accounts: Account[]; onSelect: (account: Account) => void }) {
  if (!accounts.length) return <p className="empty">Không tìm thấy tài khoản phù hợp.</p>
  return <div className="people">
    <div className="person header" aria-hidden="true">
      <span>Người dùng</span><span>Ngày đăng ký</span><span>Trạng thái</span><span/>
    </div>
    {accounts.map(user =>
      <button key={user.user_id} className="person" onClick={() => onSelect(user)}>
        <Identity user={user}/>
        <span className="signup-date">{dateText(user.created_at)}</span>
        <Badge ok={user.is_active}>{user.is_active ? 'Hoạt động' : 'Đã khóa'}</Badge>
        <ChevronRight size={17} aria-hidden="true"/>
      </button>
    )}
  </div>
}

export function Pages({ page, total, onPage }: { page: number; total: number; onPage: (page: number) => void }) {
  const last = Math.max(1, Math.ceil(total / 10))
  if (last === 1 && page === 1) return null
  return <div className="pages">
    <span>Trang {page} / {last}</span>
    <button className="icon-button" aria-label="Trang trước" disabled={page === 1} onClick={() => onPage(page - 1)}><ArrowLeft size={18}/></button>
    <button className="icon-button" aria-label="Trang sau" disabled={page >= last} onClick={() => onPage(page + 1)}><ArrowRight size={18}/></button>
  </div>
}

export function AccountDetails({ user, onClose, onSaved, onRefresh }: {
  user: Account; onClose: () => void; onSaved: (message: string) => void; onRefresh: () => void
}) {
  const modal = useRef<HTMLDialogElement>(null)
  const [confirm, setConfirm] = useState(false)
  const [reason, setReason] = useState('')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [stale, setStale] = useState(false)
  const action = user.is_active ? 'Khóa tài khoản' : 'Mở khóa tài khoản'

  useEffect(() => {
    const dialog = modal.current!
    dialog.showModal()
    return () => dialog.close()
  }, [])

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (saving || !confirm || !reason.trim() || user.is_admin || stale) return
    setSaving(true)
    setError('')
    try {
      await adminApi.setActive(user, reason)
      onSaved((user.is_active ? 'Đã khóa ' : 'Đã mở khóa ') + (user.email || user.display_name))
    } catch (e) {
      const code = (e as { code?: string }).code
      setStale(code === '40001' || code === 'P0002' || code === '42501')
      setError(errorText(e))
      setSaving(false)
    }
  }

  return <dialog ref={modal} aria-labelledby="modal-title" onCancel={event => {
    event.preventDefault()
    if (!saving) onClose()
  }}>
    <div className="section-head">
      <h2 id="modal-title">{confirm ? action : 'Thông tin người dùng'}</h2>
      <button className="icon-button" onClick={onClose} disabled={saving} aria-label="Đóng"><X size={20}/></button>
    </div>
    <div className="dialog-person"><Identity user={user}/></div>
    {!confirm ? <>
      <dl className="detail-list">
        <dt>Trạng thái</dt><dd><Badge ok={user.is_active}>{user.is_active ? 'Hoạt động' : 'Đã khóa'}</Badge></dd>
        <dt>Vai trò</dt><dd>{user.is_admin ? 'Quản trị viên' : 'Người dùng'}</dd>
        <dt>Email</dt><dd>{user.confirmed ? 'Đã xác nhận' : 'Chưa xác nhận'}</dd>
        <dt>Ngày đăng ký</dt><dd>{dateText(user.created_at, true)}</dd>
        <dt>Đăng nhập gần nhất</dt><dd>{dateText(user.last_sign_in_at, true)}</dd>
        <dt>Mã người dùng</dt><dd className="user-id">{user.user_id}</dd>
      </dl>
      {user.is_admin
        ? <p className="flex items-center gap-2 text-sm text-violet-700"><ShieldCheck size={18}/>Tài khoản quản trị được bảo vệ</p>
        : <button className={(user.is_active ? 'danger' : 'primary') + ' w-full'} onClick={() => setConfirm(true)}>
            {user.is_active ? <LockKeyhole size={17}/> : <LockKeyholeOpen size={17}/>}{action}
          </button>}
    </> : <form onSubmit={submit}>
      <p className="mb-4 text-sm leading-6 text-slate-600">{user.is_active
        ? 'Máy chủ sẽ chặn truy cập ví. SmartPay sẽ tự đăng xuất khi nhận lệnh khóa. Thiết bị ngoại tuyến sẽ kiểm tra lại khi có mạng.'
        : 'Người dùng sẽ có thể truy cập và đồng bộ ví SmartPay trở lại.'}</p>
      <label htmlFor="reason">{user.is_active ? 'Lý do khóa' : 'Lý do mở khóa'}</label>
      <textarea id="reason" maxLength={300} rows={3} required placeholder="Nhập lý do để lưu vào nhật ký"
        value={reason} onChange={event => setReason(event.target.value)} disabled={saving || stale}/>
      {error && <p role="alert" className="error-box">{error}</p>}
      <div className="mt-5 flex flex-wrap justify-end gap-3">
        <button type="button" className="secondary" disabled={saving} onClick={onClose}>Hủy</button>
        {stale ? <button className="primary" type="button" onClick={() => { onClose(); onRefresh() }}>Tải lại danh sách</button>
          : <button type="submit" className={user.is_active ? 'danger' : 'primary'} disabled={saving || !reason.trim()}>
            {saving ? 'Đang lưu…' : user.is_active ? 'Xác nhận khóa' : 'Xác nhận mở khóa'}
          </button>}
      </div>
    </form>}
  </dialog>
}
