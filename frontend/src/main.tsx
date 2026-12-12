import { useCallback, useEffect, useRef, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { ArrowRight, BarChart3, CalendarDays, ChefHat, ChevronDown, CircleDollarSign, ClipboardList, Eye, EyeOff, Grid2X2, KeyRound, LogOut, ReceiptText, UsersRound, Utensils, WifiOff, X } from 'lucide-react'
import type { FormEvent } from 'react'
import { clearToken, errorMessage, get, post } from './api'
import { hasSavedDraft, useOutbox } from './local'
import type { Notice } from './local'
import { date, roles } from './model'
import type { Employee } from './model'
import { Floor } from './screens/Floor'
import { OrderWorkspace } from './screens/OrderWorkspace'
import { Kitchen } from './screens/Kitchen'
import { Checkout } from './screens/Checkout'
import { Reservations } from './screens/Reservations'
import { Management } from './screens/Management'
import { Requests } from './screens/Requests'
import { Shifts } from './screens/Shifts'
import { Brand, Feedback, Loading } from './ui'
import './styles.css'

function Login({ onLogin }: { onLogin: (actor: Employee) => void }) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [visible, setVisible] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setError(''); setBusy(true)
    try {
      const actor = await post<Employee>('/auth/login', { username, password })
      clearToken()
      onLogin(actor)
    } catch (failure) { setError(errorMessage(failure)) }
    finally { setBusy(false) }
  }

  return <main className="login-page">
    <section className="login-brand" aria-label="Nhà hàng Sen Việt"><Brand /><div className="login-motif" aria-hidden="true"><i /><i /><i /><i /></div>
      <div className="login-intro"><Utensils size={25} strokeWidth={1.5} /><h1>Quản lý<br />phục vụ bàn</h1><p>Kết nối phục vụ, bếp và thu ngân trong cùng một ca.</p></div>
    </section>
    <section className="login-form"><div><h2>Đăng nhập</h2><p className="muted">Sử dụng tài khoản nhân viên để vào ca.</p></div>
      <form onSubmit={submit}>
        <label>Tên đăng nhập<input value={username} onChange={event => setUsername(event.target.value)} autoComplete="username" required maxLength={50} /></label>
        <div className="field"><label htmlFor="login-password">Mật khẩu</label><span className="password-field"><input id="login-password" value={password} onChange={event => setPassword(event.target.value)} type={visible ? 'text' : 'password'} autoComplete="current-password" required maxLength={200} />
          <button type="button" className="icon-button" onClick={() => setVisible(!visible)} aria-label={visible ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}>{visible ? <EyeOff size={18} /> : <Eye size={18} />}</button></span></div>
        {error && <Feedback notice={{ tone: 'error', text: error }} />}
        <button className="button primary login-submit" type="submit" disabled={busy}>{busy ? 'Đang đăng nhập…' : 'Đăng nhập'}<ArrowRight size={18} /></button>
      </form>
    </section>
  </main>
}

function PasswordDialog({ close, notify }: { close: () => void; notify: (notice: Notice) => void }) {
  const modal = useRef<HTMLDialogElement>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  useEffect(() => { modal.current?.showModal() }, [])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const values = new FormData(event.currentTarget)
    setBusy(true); setError('')
    try {
      await post('/auth/password', Object.fromEntries(values))
      notify({ tone: 'success', text: 'Đã đổi mật khẩu.' })
      close()
    } catch (failure) { setError(errorMessage(failure)) }
    finally { setBusy(false) }
  }

  return <dialog ref={modal} className="password-dialog" onCancel={close}>
    <div className="panel-heading"><h2>Đổi mật khẩu</h2><button type="button" className="icon-button" onClick={close} aria-label="Đóng"><X size={20} /></button></div>
    <form onSubmit={submit}>
      <label>Mật khẩu hiện tại<input name="current" type="password" autoComplete="current-password" required /></label>
      <label>Mật khẩu mới<input name="replacement" type="password" autoComplete="new-password" minLength={8} required /></label>
      <label>Nhập lại mật khẩu mới<input name="confirmation" type="password" autoComplete="new-password" minLength={8} required /></label>
      {error && <Feedback notice={{ tone: 'error', text: error }} />}
      <button type="submit" className="button primary" disabled={busy}>{busy ? 'Đang lưu…' : 'Lưu mật khẩu'}</button>
    </form>
  </dialog>
}

type Screen = 'floor' | 'ready' | 'kitchen' | 'checkout' | 'history' | 'reservations' | 'catalog' | 'areas' | 'staff' | 'revenue' | 'dish-requests' | 'payment-requests' | 'requests' | 'shifts'
const menus = {
  PHUC_VU: [{ id: 'floor', label: 'Sơ đồ bàn', icon: Grid2X2 }, { id: 'ready', label: 'Món chờ giao', icon: Utensils }, {id:'requests',label:'Yêu cầu của tôi',icon:ClipboardList}],
  LE_TAN: [{id:'reservations',label:'Lịch đặt bàn',icon:CalendarDays},{ id: 'floor', label: 'Sơ đồ bàn', icon: Grid2X2 }],
  BEP: [{ id: 'kitchen', label: 'Danh sách bếp', icon: ChefHat }],
  THU_NGAN: [{ id: 'checkout', label: 'Thanh toán', icon: CircleDollarSign }, { id: 'history', label: 'Lịch sử hóa đơn', icon: ReceiptText },
    {id:'requests',label:'Yêu cầu của tôi',icon:ClipboardList},{id:'shifts',label:'Đối soát và chốt ca',icon:BarChart3}],
  QUAN_LY: [{id:'dish-requests',label:'Duyệt yêu cầu món',icon:ChefHat},{id:'payment-requests',label:'Duyệt thanh toán',icon:ClipboardList},
    {id:'catalog',label:'Quản lý thực đơn',icon:Utensils},{id:'areas',label:'Bàn và khu vực',icon:Grid2X2},{id:'staff',label:'Nhân viên',icon:UsersRound},
    {id:'revenue',label:'Thống kê doanh thu',icon:BarChart3},{id:'shifts',label:'Đối soát và chốt ca',icon:CircleDollarSign},
    {id:'history',label:'Lịch sử hóa đơn',icon:ReceiptText}],
} as const

function Workbench({ actor, onLogout }: { actor: Employee; onLogout: () => void }) {
  const [screen, setScreen] = useState<Screen>(menus[actor.role][0].id)
  const [orderId, setOrderId] = useState<number | null>(null)
  const [revision, setRevision] = useState(0)
  const [connected, setConnected] = useState(false)
  const [notice, setNotice] = useState<Notice | null>(null)
  const [menuOpen, setMenuOpen] = useState(false)
  const [passwordOpen, setPasswordOpen] = useState(false)
  const refresh = useCallback(() => setRevision(value => value + 1), [])
  const outbox = useOutbox(actor.id, setNotice, refresh)

  useEffect(() => {
    const stream = new EventSource('/api/v1/events')
    stream.onopen = () => { setConnected(true); refresh() }
    stream.onerror = () => { setConnected(false); refresh() }
    stream.addEventListener('change', refresh)
    return () => stream.close()
  }, [refresh])

  useEffect(() => {
    if (connected) return
    const timer = window.setInterval(refresh, 3000)
    return () => window.clearInterval(timer)
  }, [connected, refresh])

  useEffect(() => {
    let last = Date.now()
    const activity = () => {
      if (Date.now() - last < 30_000) return
      last = Date.now()
      void post('/auth/activity').catch(() => {})
    }
    window.addEventListener('pointerdown', activity)
    window.addEventListener('keydown', activity)
    return () => {
      window.removeEventListener('pointerdown', activity)
      window.removeEventListener('keydown', activity)
    }
  }, [])

  useEffect(() => {
    if (!notice || notice.tone !== 'success') return
    const timer = window.setTimeout(() => setNotice(null), 4500)
    return () => window.clearTimeout(timer)
  }, [notice])

  function navigate(target: Screen) { setScreen(target); setOrderId(null); setNotice(null) }

  async function logout() {
    if (actor.role === 'PHUC_VU') {
      const hasDraft = await hasSavedDraft(actor.id).catch(() => false)
      if ((hasDraft || outbox.pending.length > 0) &&
        !window.confirm('Bản nháp và lượt gửi chờ xử lý sẽ được giữ trên thiết bị. Bạn muốn đăng xuất?')) return
    }
    try { await post('/auth/logout'); onLogout() }
    catch (error) { setNotice({ tone: 'error', text: errorMessage(error) }) }
  }

  return <div className="app-shell">
    <aside className="sidebar"><Brand />
      <nav aria-label="Không gian làm việc">{menus[actor.role].map(item => <button type="button" key={item.id}
        className={screen === item.id ? 'nav-item active' : 'nav-item'} aria-current={screen === item.id ? 'page' : undefined}
        onClick={() => navigate(item.id)}><item.icon size={19} />{item.label}</button>)}</nav>
      <div className="account-area">{menuOpen && <div className="account-menu">
        <button type="button" onClick={() => { setPasswordOpen(true); setMenuOpen(false) }}><KeyRound size={17} /> Đổi mật khẩu</button>
        <button type="button" onClick={logout}><LogOut size={17} /> Đăng xuất</button>
      </div>}
      <button className="account-button" type="button" aria-expanded={menuOpen} onClick={() => setMenuOpen(!menuOpen)}>
        <span className="avatar">{actor.name.split(' ').slice(-2).map(part => part[0]).join('')}</span>
        <span><strong>{actor.name}</strong><small>{roles[actor.role]}</small></span><ChevronDown size={16} />
      </button></div>
    </aside>
    <div className="app-content"><header className="topbar">
      <span className="topbar-title">{roles[actor.role]}</span>
      <div><span className="topbar-date"><CalendarDays size={16} /> {date(new Date())}</span>
        <span className={`connection ${connected ? 'connected' : ''}`}>{connected ? <i /> : <WifiOff size={14} />}{connected ? 'Đã kết nối' : 'Đang kết nối lại'}</span></div>
    </header>
      <main className="workspace">
        {notice && <Feedback notice={notice} dismiss={() => setNotice(null)} />}
        {(screen === 'floor' || screen === 'ready') && (orderId === null
          ? <Floor key={screen} actor={actor} readyOnly={screen === 'ready'} revision={revision} refresh={refresh} notify={setNotice} openOrder={setOrderId} />
          : <OrderWorkspace key={orderId} actor={actor} id={orderId} revision={revision} refresh={refresh} notify={setNotice} focusSent={screen === 'ready'}
              outbox={outbox} back={() => setOrderId(null)} />)}
        {screen === 'kitchen' && <Kitchen revision={revision} connected={connected} notify={setNotice} outbox={outbox} refresh={refresh}/>}
        {(screen === 'checkout' || screen === 'history') && <Checkout key={screen} revision={revision} refresh={refresh}
          notify={setNotice} history={screen === 'history'} canCollect={actor.role==='THU_NGAN'}/>}
        {screen==='reservations'&&<Reservations revision={revision} refresh={refresh} notify={setNotice}/>}
        {(['catalog','areas','staff','revenue'] as const).map(item=>screen===item?<Management key={item} screen={item} revision={revision} refresh={refresh} notify={setNotice}/>:null)}
        {(screen==='dish-requests'||screen==='payment-requests'||screen==='requests')&&<Requests key={screen} actor={actor}
          dishes={screen==='requests'?undefined:screen==='dish-requests'} revision={revision} refresh={refresh} notify={setNotice}/>}
        {screen==='shifts'&&<Shifts actor={actor} revision={revision} refresh={refresh} notify={setNotice}/>}
      </main>
    </div>
    {passwordOpen && <PasswordDialog notify={setNotice} close={() => setPasswordOpen(false)} />}
  </div>
}

function App() {
  const [actor, setActor] = useState<Employee | null | undefined>(undefined)
  const logout = useCallback(() => { clearToken(); setActor(null) }, [])
  useEffect(() => {
    const controller = new AbortController()
    window.addEventListener('session-expired', logout)
    get<Employee | undefined>('/auth/session', controller.signal).then(employee => setActor(employee ?? null))
      .catch(() => { if (!controller.signal.aborted) logout() })
    return () => { controller.abort(); window.removeEventListener('session-expired', logout) }
  }, [logout])

  if (actor === undefined) return <div className="app-loading"><Loading /></div>
  return actor ? <Workbench key={actor.id} actor={actor} onLogout={logout} /> : <Login onLogin={setActor} />
}

createRoot(document.getElementById('root')!).render(<App />)
