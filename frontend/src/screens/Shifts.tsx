import { useState } from 'react'
import { Check, Printer } from 'lucide-react'
import { errorMessage, post, useResource } from '../api'
import type { Notice } from '../local'
import { billCode, date, money, restaurantDay, restaurantInputTime, time } from '../model'
import type { Employee } from '../model'
import { Empty, Feedback, PageHeading } from '../ui'

type Totals={cash:number;transfer:number;discount:number;count:number;canceled:number[];difference:number;outstanding:string[]}
type Report=Omit<Totals,'outstanding'>&{id:number;from:string;to:string;cashierId:number;cashier:string;manager:string|null;opening:number;counted:number;note:string|null;state:string}
type Cashier={id:number;name:string}

export function Shifts({actor,revision,refresh,notify}:{actor:Employee;revision:number;refresh:()=>void;notify:(notice:Notice)=>void}) {
  const manager=actor.role==='QUAN_LY'
  const today=restaurantDay()
  const [from,setFrom]=useState(`${today}T10:00`)
  const [to,setTo]=useState(`${today}T22:30`)
  const [cashier,setCashier]=useState('')
  const [opening,setOpening]=useState(0)
  const [counted,setCounted]=useState(0)
  const [note,setNote]=useState('')
  const [preview,setPreview]=useState<Totals|null>(null)
  const [selection,setSelection]=useState<number|null>(null)
  const [error,setError]=useState('')
  const [busy,setBusy]=useState(false)
  const staff=useResource<Cashier[]>('/shifts/cashiers',revision)?.data??[]
  const history=useResource<Report[]>('/shifts',revision)?.data??[]
  const report=history.find(r=>r.id===selection)
  const effectiveCashier=cashier||String(staff[0]?.id??'')

  async function save(mode:'preview'|'prepare'|'close') {
    setBusy(true);setError('')
    const body={from:`${from}:00+07:00`,to:`${to}:00+07:00`,cashier:effectiveCashier?Number(effectiveCashier):null,opening,counted,note}
    try {
      if(mode!=='preview') { const id=await post<number>(mode==='close'?'/shifts':'/shifts/prepare',body);setPreview(null);setSelection(id);refresh();
        notify({tone:'success',text:mode==='close'?`Đã khóa biên bản ca ${id}.`:`Đã gửi biên bản ca ${id} để quản lý chốt.`}) }
      else {setPreview(await post<Totals>('/shifts/preview',body));setSelection(null)}
    } catch(failure){setError(errorMessage(failure))}
    finally{setBusy(false)}
  }
  function show(report:Report) {
    setSelection(report.id);setPreview(null)
    setFrom(restaurantInputTime(new Date(report.from)));setTo(restaurantInputTime(new Date(report.to)))
    setCashier(String(report.cashierId));setOpening(report.opening);setCounted(report.counted);setNote(report.note??'')
  }
  const total=report??preview
  return <><PageHeading title="Đối soát và chốt ca">Đối chiếu doanh thu hệ thống với số tiền thực đếm.</PageHeading>
    <div className="ops-split"><section className="panel ops-panel"><h2>Thông tin ca</h2><form className="workflow-form" onSubmit={e=>{e.preventDefault();void save('preview')}} onChange={()=>{setPreview(null);setSelection(null)}}>
      <div className="form-grid"><label>Bắt đầu<input type="datetime-local" required value={from} onChange={e=>setFrom(e.target.value)}/></label>
      <label>Kết thúc<input type="datetime-local" required value={to} onChange={e=>setTo(e.target.value)}/></label></div>
      <label>Thu ngân<select value={effectiveCashier} onChange={e=>setCashier(e.target.value)}>{staff.map(s=><option key={s.id} value={s.id}>{s.name}</option>)}</select></label>
      <div className="form-grid"><label>Quỹ đầu ca (VND)<input type="number" min={0} value={opening} onChange={e=>setOpening(Number(e.target.value))}/></label>
      <label>Tiền thực đếm (VND)<input type="number" min={0} value={counted} onChange={e=>setCounted(Number(e.target.value))}/></label></div>
      <label>Ghi chú bàn giao<textarea maxLength={255} value={note} onChange={e=>setNote(e.target.value)}/></label>
      {error&&<Feedback notice={{tone:'error',text:error}}/>}<div className="button-row"><button className="button secondary" disabled={busy}>Đối soát</button>
        {preview&&!manager&&<button type="button" className="button primary" disabled={busy} onClick={()=>save('prepare')}>Gửi quản lý chốt ca</button>}
        {manager&&(preview||report?.state==='CHO_CHOT')&&<button type="button" className="button primary" disabled={busy} onClick={()=>save('close')}><Check size={17}/> Xác nhận chốt ca</button>}</div>
    </form></section><aside className="panel ops-panel"><h2>Biên bản chốt ca</h2>{history.length===0&&<Empty title="Chưa có biên bản"/>}
      <div className="ops-list">{history.map(r=><button className={`queue-row ${r.id===selection?'queue-selected':''}`} onClick={()=>show(r)} key={r.id}><span><strong>Ca {r.id} · {r.cashier}</strong><small>{date(r.from)} · {time(r.from)}–{time(r.to)} · {r.state==='DA_CHOT'?'Đã chốt':'Chờ chốt'}</small></span></button>)}</div>
    </aside></div>
    {total&&<section className="panel ops-panel shift-summary"><div className="panel-heading"><h2>{report?`Biên bản ca ${report.id}`:'Kết quả đối soát'}</h2>
      {report?.state==='DA_CHOT'&&<button className="button secondary no-print" onClick={()=>window.print()}><Printer size={17}/> In biên bản</button>}</div>
      {report&&<p>{report.cashier} · {date(report.from)} {time(report.from)}–{time(report.to)}{report.manager?` · Quản lý ${report.manager}`:' · Chờ quản lý xác nhận'}</p>}
      <div className="metric-grid">{[['Hóa đơn đã thu',String(total.count)],['Tiền mặt',money(total.cash)],['Chuyển khoản',money(total.transfer)],['Chênh lệch',money(total.difference)]].map(([label,value])=><div className="metric" key={label}><span><small>{label}</small><strong>{value}</strong></span></div>)}</div>
      <p>Giảm giá {money(total.discount)} · Hóa đơn đã hủy {total.canceled.map(billCode).join(', ')||'0'}</p>
      {report&&<p>Quỹ đầu ca {money(report.opening)} · Thực đếm {money(report.counted)} {report.note&&`· ${report.note}`}</p>}
      {preview&&preview.outstanding.length>0&&<Feedback notice={{tone:'warning',text:`Bàn còn chờ thanh toán: ${preview.outstanding.join(', ')}. Ghi rõ khi bàn giao.`}}/>}
    </section>}
  </>
}
