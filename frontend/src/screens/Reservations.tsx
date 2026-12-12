import { CalendarDays, ChevronLeft, ChevronRight, Plus, Search } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import { errorMessage, post, useResource } from '../api'
import type { Notice } from '../local'
import { restaurantDay, restaurantInputTime, searchText, time } from '../model'
import type { FloorTable } from '../model'
import { Dialog, Empty, Feedback, PageHeading } from '../ui'

type Booking = { id: number; tableId: string; name: string; phone: string; arrival: string; guests: number; area: string|null; note: string|null; state: string }
type Option = { id: string; area: string; seats: number; available: boolean; reason: string|null }
type Form = { tableId: string; name: string; phone: string; arrival: string; guests: number; area: string; note: string }
const labels: Record<string, string> = { DA_XAC_NHAN:'Đã xác nhận', DA_CHECK_IN:'Đã check-in', DA_HUY:'Đã hủy', KHONG_DEN:'Không đến' }
const code = (id: number) => `PD-${String(id).padStart(4,'0')}`
const timeColumns = Array.from({length:26},(_,index)=>`${10+Math.floor(index/2)}:${index%2?'30':'00'}`)
type Props = { revision: number; refresh: () => void; notify: (notice: Notice) => void }

export function Reservations({revision,refresh,notify}: Props) {
  const [day,setDay]=useState(restaurantDay)
  const [search,setSearch]=useState('')
  const [area,setArea]=useState('A')
  const [selected,setSelected]=useState<number|null>(null)
  const [editing,setEditing]=useState<Booking|true|null>(null)
  const [cancelling,setCancelling]=useState(false)
  const [reason,setReason]=useState('')
  const [working,setWorking]=useState(false)
  const bookings=useResource<Booking[]>(`/reservations?day=${day}`,revision)
  const floor=useResource<FloorTable[]>('/tables',revision)?.data??[]
  const filtered=(bookings?.data??[]).filter(b=>searchText(`${b.name} ${b.phone} ${code(b.id)} ${b.tableId}`).includes(searchText(search)))
  const chosen=filtered.find(b=>b.id===selected)
  const areas=Array.from(new Map(floor.map(table=>[table.area,table.areaName])))

  function navigate(delta: number) {
    const next=new Date(`${day}T12:00:00+07:00`); next.setUTCDate(next.getUTCDate()+delta); setDay(restaurantDay(next)); setSelected(null)
  }
  async function action(path: string, input?: object) {
    setWorking(true)
    try { await post(path,input); notify({tone:'success',text:'Đã cập nhật phiếu đặt.'}); setCancelling(false); refresh() }
    catch(error) { notify({tone:'error',text:errorMessage(error)}) }
    finally { setWorking(false) }
  }
  return <>
    <PageHeading title="Lịch đặt bàn" actions={<button type="button" className="button primary" onClick={()=>setEditing(true)}><Plus size={18}/> Đặt bàn mới</button>}>
      Xem lịch phục vụ theo ngày và xác nhận khách đến.
    </PageHeading>
    <div className="ops-toolbar"><button className="icon-button" aria-label="Ngày trước" onClick={()=>navigate(-1)}><ChevronLeft/></button>
      <input aria-label="Ngày đặt bàn" type="date" value={day} onChange={event=>{ if(event.target.value) setDay(event.target.value) }}/>
      <button className="icon-button" aria-label="Ngày sau" onClick={()=>navigate(1)}><ChevronRight/></button>
      <div className="area-tabs">{areas.map(([id,name])=><button key={id} className={area===id?'selected':''} aria-pressed={area===id} onClick={()=>setArea(id)}>{name}</button>)}</div>
      <label className="search-field"><Search size={17}/><input value={search} onChange={e=>setSearch(e.target.value)} placeholder="Mã phiếu, tên, SĐT" aria-label="Tìm phiếu đặt"/></label>
    </div>
    {bookings?.error&&<Feedback notice={{tone:'error',text:bookings.error}}/>}
    <div className="ops-split"><section className="panel ops-panel"><h2>Lịch theo bàn</h2><div className="calendar-scroll">
      <table className="calendar-grid"><thead><tr><th scope="col">Bàn</th>{timeColumns.map(column=><th key={column} scope="col">{column}</th>)}</tr></thead>
        <tbody>{floor.filter(t=>t.area===area).map(t=><tr key={t.id}><th scope="row">{t.id}</th>{timeColumns.map(column=><td key={column}>
          {filtered.filter(b=>b.tableId===t.id&&time(b.arrival).slice(0,2)===column.slice(0,2)&&(Number(time(b.arrival).slice(3))>=30)===(column.endsWith('30')))
            .map(b=><button key={b.id} className={`calendar-slot ${b.state === 'DA_HUY'?'cancelled':''}`} onClick={()=>setSelected(b.id)}>{b.name}<small>{time(b.arrival)} · {b.guests} khách</small></button>)}
        </td>)}</tr>)}</tbody></table></div>
      <p className="muted help-text">Cuộn ngang để xem các khung giờ đến cuối ca.</p></section>
      <aside className="panel ops-panel"><h2>Phiếu trong ngày</h2>{filtered.length===0&&<Empty title="Chưa có phiếu phù hợp" icon={<CalendarDays size={22}/>}/>}
        <div className="ops-list">{filtered.map(b=><button className={`queue-row ${selected===b.id?'queue-selected':''}`} key={b.id} onClick={()=>setSelected(b.id)}>
          <span><strong>{b.name}</strong><small>{code(b.id)} · Bàn {b.tableId} · {b.guests} khách · {time(b.arrival)}</small></span><span className="section-count">{labels[b.state]}</span></button>)}</div>
        {chosen&&<div className="workflow-detail"><h3>{code(chosen.id)} · {chosen.name}</h3><p>{chosen.phone} · {labels[chosen.state]}</p>{chosen.note&&<p>{chosen.note}</p>}
          {chosen.state==='DA_XAC_NHAN'&&<div className="button-row"><button className="button primary" disabled={working} onClick={()=>action(`/reservations/${chosen.id}/check-in`)}>Check-in</button>
            <button className="button secondary" onClick={()=>setEditing(chosen)}>Sửa phiếu</button><button className="button danger" onClick={()=>{setReason('');setCancelling(true)}}>Hủy phiếu</button></div>}</div>}
      </aside></div>
    {editing&&<BookingEditor value={editing===true?null:editing} day={day} revision={revision} areas={areas} close={()=>setEditing(null)} saved={booking=>{
      setEditing(null);setDay(restaurantDay(new Date(booking.arrival)));setSelected(booking.id);refresh();notify({tone:'success',text:`Đã lưu ${code(booking.id)}.`})
    }}/>}
    {cancelling&&chosen&&<Dialog title={`Hủy ${code(chosen.id)}`} close={()=>setCancelling(false)}><form className="workflow-form" onSubmit={e=>{e.preventDefault();void action(`/reservations/${chosen.id}/cancel`,{reason})}}>
      <label>Lý do hủy<textarea required maxLength={255} value={reason} onChange={e=>setReason(e.target.value)}/></label><button className="button danger" disabled={working}>Xác nhận hủy</button>
    </form></Dialog>}
  </>
}

function BookingEditor({value,day,revision,areas,close,saved}:{value:Booking|null;day:string;revision:number;areas:[string,string][];close:()=>void;saved:(b:Booking)=>void}) {
  const [form,setForm]=useState<Form>(()=>value?{...value,arrival:restaurantInputTime(new Date(value.arrival)),area:value.area??'',note:value.note??''}
    :{tableId:'',name:'',phone:'',arrival:`${day}T18:30`,guests:2,area:'',note:''})
  const [error,setError]=useState('')
  const [busy,setBusy]=useState(false)
  const key=form.arrival&&form.guests>0?`/reservations/options?${new URLSearchParams({at:`${form.arrival}:00+07:00`,guests:String(form.guests),...(value?{except:String(value.id)}:{})})}`:null
  const options=useResource<Option[]>(key,revision)
  const available=options?.data?.some(o=>o.id===form.tableId&&o.available)
  const edit=<K extends keyof Form>(field:K,value:Form[K])=>setForm(previous=>({...previous,[field]:value}))
  async function submit(event:FormEvent) {
    event.preventDefault();setBusy(true);setError('')
    try { saved(await post<Booking>(value?`/reservations/${value.id}`:'/reservations',{...form,arrival:`${form.arrival}:00+07:00`})) }
    catch(failure){setError(errorMessage(failure))}
    finally{setBusy(false)}
  }
  return <Dialog title={value?`Sửa phiếu ${code(value.id)}`:'Đặt bàn mới'} close={close} wide><form className="workflow-form" onSubmit={submit}>
    <div className="form-grid"><label>Ngày giờ đến<input type="datetime-local" required value={form.arrival} onChange={e=>edit('arrival',e.target.value)}/></label>
      <label>Số người<input type="number" min={1} max={100} required value={form.guests} onChange={e=>edit('guests',Number(e.target.value))}/></label>
      <label>Khu vực mong muốn<select value={form.area} onChange={e=>{edit('area',e.target.value);edit('tableId','')}}><option value="">Tất cả khu vực</option>{areas.map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></label>
      <label>Bàn<select required value={form.tableId} onChange={e=>edit('tableId',e.target.value)}><option value="">Chọn bàn</option>{options?.data?.filter(o=>!form.area||o.area===form.area).map(o=><option key={o.id} disabled={!o.available} value={o.id}>{o.id} · {o.seats} chỗ{o.reason?` · ${o.reason}`:''}</option>)}</select></label>
      <label>Tên khách<input required maxLength={100} value={form.name} onChange={e=>edit('name',e.target.value)}/></label>
      <label>Điện thoại<input type="tel" required maxLength={20} value={form.phone} onChange={e=>edit('phone',e.target.value)}/></label></div>
    <label>Ghi chú<textarea maxLength={255} value={form.note} onChange={e=>edit('note',e.target.value)}/></label>
    {(error||options?.error)&&<Feedback notice={{tone:'error',text:error||options?.error||''}}/>}<button className="button primary" disabled={busy||!available}>Lưu phiếu</button>
  </form></Dialog>
}
