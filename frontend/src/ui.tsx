import { AlertCircle, CheckCircle2, CircleHelp, Clock3, Flower2, X } from 'lucide-react'
import type { ReactNode } from 'react'
import { useEffect, useRef } from 'react'
import { lineState, tableState } from './model'
import type { LineState, TableState } from './model'
import type { Notice } from './local'

export function Brand() {
  return <div className="brand"><span className="brand-icon"><Flower2 size={23} strokeWidth={1.7} /></span><span>Sen Việt<small>Quản lý phục vụ bàn</small></span></div>
}

export function TableBadge({ state }: { state: TableState }) {
  return <span className={`status status-${state.toLowerCase()}`}><i />{tableState[state]}</span>
}

export function LineBadge({ state }: { state: LineState }) {
  return <span className={`status status-${state.toLowerCase()}`}><i />{lineState[state]}</span>
}

export function PageHeading({ title, children, actions }: { title: string; children?: ReactNode; actions?: ReactNode }) {
  return <div className="page-heading"><div><h1>{title}</h1>{children && <p>{children}</p>}</div>{actions && <div className="page-actions">{actions}</div>}</div>
}

export function Empty({ title, children, icon }: { title: string; children?: ReactNode; icon?: ReactNode }) {
  return <div className="empty"><span className="empty-icon">{icon ?? <CircleHelp size={23} />}</span><strong>{title}</strong>{children && <p>{children}</p>}</div>
}

export function Loading() { return <div className="loading" role="status"><Clock3 size={16} /> Đang tải dữ liệu…</div> }

export function Feedback({ notice, dismiss }: { notice: Notice; dismiss?: () => void }) {
  const Icon = notice.tone === 'success' ? CheckCircle2 : AlertCircle
  return <div className={`feedback feedback-${notice.tone}`} role={notice.tone === 'error' ? 'alert' : 'status'}>
    <Icon size={18} /><span>{notice.text}</span>{dismiss && <button className="icon-button" type="button" onClick={dismiss} aria-label="Đóng thông báo"><X size={17} /></button>}
  </div>
}

export function Dialog({ title, close, children, wide }: { title: string; close: () => void; children: ReactNode; wide?: boolean }) {
  const modal = useRef<HTMLDialogElement>(null)
  useEffect(() => { modal.current?.showModal() }, [])
  return <dialog ref={modal} className={`workflow-dialog ${wide ? 'dialog-wide' : ''}`} onCancel={close} aria-label={title}>
    <header className="panel-heading"><h2>{title}</h2><button type="button" className="icon-button" onClick={close} aria-label="Đóng"><X size={20} /></button></header>
    {children}
  </dialog>
}
