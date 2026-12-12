import { Armchair, ArrowRight, Check, CircleDollarSign, Grid2X2, Minus, Plus, Search, Sparkles, UsersRound, Utensils } from 'lucide-react'
import { useState } from 'react'
import { errorMessage, post, useResource } from '../api'
import type { Notice } from '../local'
import { orderCode, searchText, tableState } from '../model'
import type { Employee, FloorTable, Order, TableState } from '../model'
import { Dialog, Empty, Feedback, Loading, PageHeading, TableBadge } from '../ui'
import { ReasonDialog } from './Requests'

type Props = { actor: Employee; readyOnly: boolean; revision: number; refresh: () => void; notify: (notice: Notice) => void; openOrder: (id: number) => void }
const metrics = [
  { state: 'TRONG', label: 'Bàn trống', icon: Armchair },
  { state: 'DA_DAT', label: 'Đã đặt', icon: Check },
  { state: 'CO_KHACH', label: 'Có khách', icon: UsersRound },
  { state: 'CHO_THANH_TOAN', label: 'Chờ thanh toán', icon: CircleDollarSign },
  { state: 'DANG_DON', label: 'Đang dọn', icon: Sparkles },
  { state: 'DA_GOP', label: 'Đã gộp', icon: Grid2X2 },
] as const

export function Floor({ actor, readyOnly, revision, refresh, notify, openOrder }: Props) {
  const request = useResource<FloorTable[]>('/tables', revision)
  const tables = request?.data ?? []
  const [area, setArea] = useState<string | null>(readyOnly ? null : 'A')
  const [state, setState] = useState<TableState | null>(null)
  const [selected, setSelected] = useState<string | null>(null)
  const [search, setSearch] = useState('')
  const [guests, setGuests] = useState(2)
  const [busy, setBusy] = useState(false)
  const [transfer, setTransfer] = useState<'move'|'merge'|null>(null)
  const [walkout, setWalkout] = useState(false)
  const [actionError, setActionError] = useState('')
  const areas = Array.from(new Map(tables.map(table => [table.area, table.areaName])))
  const filtered = tables.filter(table => (!area || table.area === area) && (!state || table.state === state) &&
    (!readyOnly || table.ready > 0) && (!search || searchText(`${table.id} ${table.areaName}`).includes(searchText(search.trim()))))
  const chosen = filtered.find(table => table.id === selected) ?? filtered[0]
  const canServe = actor.role === 'PHUC_VU'
  const guestCount = chosen?.checkedIn && chosen.bookedGuests ? chosen.bookedGuests : Math.min(guests, chosen?.seats ?? guests)
  const openable = chosen?.state === 'TRONG' || chosen?.state === 'DA_DAT' && chosen.checkedIn

  async function open() {
    if (!chosen) return
    setBusy(true)
    try {
      const order = await post<Order>(`/tables/${chosen.id}/open`, { guests: guestCount })
      refresh(); openOrder(order.id)
      notify({ tone: 'success', text: `Đã mở bàn ${chosen.id}.` })
    } catch (error) { notify({ tone: 'error', text: errorMessage(error) }); refresh() }
    finally { setBusy(false) }
  }

  async function clean() {
    if (!chosen) return
    setBusy(true)
    try {
      await post(`/tables/${chosen.id}/clean`)
      notify({ tone: 'success', text: `Bàn ${chosen.id} đã dọn xong.` }); refresh()
    } catch (error) { notify({ tone: 'error', text: errorMessage(error) }); refresh() }
    finally { setBusy(false) }
  }

  async function requestWalkout(reason:string) {
    if(!chosen?.orderId) return
    setBusy(true);setActionError('')
    try {const id=await post<number>(`/orders/${chosen.orderId}/close-request`,{reason,walkedOut:true});setWalkout(false);refresh();notify({tone:'success',text:`Đã gửi yêu cầu YC-${id}.`})}
    catch(error){setActionError(errorMessage(error))}
    finally{setBusy(false)}
  }

  return <>
    <PageHeading title={readyOnly ? 'Món chờ giao' : 'Sơ đồ bàn'} actions={<span className="section-count"><Grid2X2 size={16} />{tables.length} bàn</span>}>
      {readyOnly ? 'Chọn bàn có món bếp đã hoàn tất để xác nhận giao.' : 'Theo dõi trạng thái bàn và lượt phục vụ theo khu vực.'}
    </PageHeading>
    {request?.error && <Feedback notice={{ tone: 'error', text: request.error }} />}
    {!request?.data && !request?.error && <Loading />}
    {!readyOnly && <div className="metric-grid floor-metrics">{metrics.map(metric => <button className={`metric ${state === metric.state ? 'metric-active' : ''}`}
      type="button" key={metric.state} aria-pressed={state === metric.state} onClick={() => { setArea(null); setState(state === metric.state ? null : metric.state) }}>
      <span className={`metric-icon status-${metric.state.toLowerCase()}`}><metric.icon size={20} /></span><span><small>{metric.label}</small><strong>{tables.filter(table => table.state === metric.state).length}</strong></span>
    </button>)}</div>}
    <div className="floor-layout"><section className="panel floor-panel" aria-label="Khu vực bàn">
      <div className="floor-toolbar"><div className="area-tabs" aria-label="Lọc khu vực">
        <button type="button" className={area === null ? 'selected' : ''} aria-pressed={area === null} onClick={() => setArea(null)}>Tất cả</button>
        {areas.map(([key, name]) => <button type="button" key={key} className={area === key ? 'selected' : ''} aria-pressed={area === key}
          onClick={() => setArea(key)}>{name}</button>)}
      </div><label className="search-field"><Search size={17} /><input value={search} onChange={event => setSearch(event.target.value)} placeholder="Tìm bàn" aria-label="Tìm bàn" /></label></div>
      <div className="floor-panel-body">
        {state && <div className="active-filter">Đang lọc {tableState[state]} <button type="button" className="text-button" onClick={() => setState(null)}>Bỏ lọc</button></div>}
        {filtered.length === 0 && request?.data && <Empty title={readyOnly ? 'Chưa có món chờ giao' : 'Không có bàn phù hợp'} icon={<Grid2X2 size={23} />} />}
        {areas.filter(([key]) => filtered.some(table => table.area === key)).map(([key, name]) => <div className="zone" key={key}>
          <h2>{name}<span>{filtered.filter(table => table.area === key).length} bàn</span></h2>
          <div className="table-grid">{filtered.filter(table => table.area === key).map(table => <button type="button" key={table.id}
            className={`table-tile tile-${table.state.toLowerCase()} ${chosen?.id === table.id ? 'tile-selected' : ''}`}
            aria-label={`Bàn ${table.id}, ${tableState[table.state]}, ${table.guests === null ? `${table.seats} chỗ` : `${table.guests} khách`}${table.ready > 0 ? `, ${table.ready} món chờ giao` : ''}`}
            aria-pressed={chosen?.id === table.id} onClick={() => { setSelected(table.id); setGuests(Math.min(2, table.seats)) }}>
            <strong>{table.id}</strong><TableBadge state={table.state}/><span className="tile-meta"><UsersRound size={14} />{table.guests === null ? `${table.seats} chỗ` : `${table.guests}/${table.seats} khách`}</span>
            {table.ready > 0 && <span className="ready-flag"><Utensils size={13} /> {table.ready} chờ giao</span>}
          </button>)}</div>
        </div>)}
      </div>
    </section>
    <aside className="panel floor-detail" aria-label="Thông tin bàn">
      {chosen ? <><div className="detail-title"><span className="detail-icon"><Armchair size={25} /></span><div><h2>Bàn {chosen.id}</h2><p>{chosen.areaName}</p></div></div>
        <TableBadge state={chosen.state} /><dl className="data-list"><div><dt>Sức chứa</dt><dd>{chosen.seats} chỗ</dd></div>
          {chosen.guests !== null && <div><dt>Đang phục vụ</dt><dd>{chosen.guests} khách</dd></div>}
          {canServe && chosen.orderId !== null && <div><dt>Order</dt><dd>{orderCode(chosen.orderId)}</dd></div>}
          {chosen.mainTable && <div><dt>Bàn chính</dt><dd>{chosen.mainTable}</dd></div>}
          {chosen.arrival&&<div><dt>Giờ hẹn</dt><dd>{new Date(chosen.arrival).toLocaleTimeString('vi-VN',{hour:'2-digit',minute:'2-digit',timeZone:'Asia/Ho_Chi_Minh'})} · {chosen.bookedGuests} khách</dd></div>}
          {chosen.state==='DA_DAT'&&<div><dt>Check-in</dt><dd>{chosen.checkedIn?'Khách đã đến':'Chưa xác nhận'}</dd></div>}
        </dl>
        {canServe && openable && <div className="detail-actions">{!chosen.checkedIn&&<div className="stepper-row"><span>Số khách</span><div className="stepper">
          <button type="button" onClick={() => setGuests(guestCount - 1)} disabled={busy || guestCount <= 1} aria-label="Giảm số khách"><Minus size={17} /></button>
          <output>{guestCount}</output><button type="button" onClick={() => setGuests(guestCount + 1)} disabled={busy || guestCount >= chosen.seats} aria-label="Tăng số khách"><Plus size={17} /></button>
        </div></div>}<button type="button" className="button primary" onClick={open} disabled={busy}>Mở bàn<ArrowRight size={17} /></button></div>}
        {canServe && chosen.orderId !== null && <button type="button" className="button primary full" onClick={() => openOrder(chosen.orderId!)}>
          {chosen.ready > 0 ? 'Xem món chờ giao' : chosen.state === 'CO_KHACH' ? 'Xem order và gọi món' : 'Xem order'}<ArrowRight size={17} />
        </button>}
        {canServe && chosen.orderId!==null && chosen.state==='CO_KHACH'&&<div className="button-row"><button className="button secondary" disabled={tables.some(t=>t.mainTable===chosen.id)}
          onClick={()=>setTransfer('move')}>Chuyển bàn</button><button className="button secondary" onClick={()=>setTransfer('merge')}>Gộp bàn</button></div>}
        {canServe && chosen.orderId!==null && chosen.state==='CHO_THANH_TOAN'&&<button className="button danger full" onClick={()=>{setActionError('');setWalkout(true)}}>Báo khách bỏ về</button>}
        {canServe && chosen.state === 'DANG_DON' && <button type="button" className="button primary full" disabled={busy} onClick={clean}><Check size={17} /> Báo đã dọn</button>}
      </> : <Empty title="Chọn bàn để xem chi tiết" icon={<Armchair size={23} />} />}
    </aside></div>
    {transfer&&chosen&&<TableTransfer initial={transfer} source={chosen} tables={tables} close={()=>setTransfer(null)} saved={message=>{setTransfer(null);refresh();notify({tone:'success',text:message})}}/>}
    {walkout&&<ReasonDialog title="Đề nghị đóng order do khách bỏ về" close={()=>setWalkout(false)} submit={requestWalkout} busy={busy} error={actionError}/>}
  </>
}

function TableTransfer({initial,source,tables,close,saved}:{initial:'move'|'merge';source:FloorTable;tables:FloorTable[];close:()=>void;saved:(message:string)=>void}) {
  const [mode,setMode]=useState(initial)
  const [chosen,setChosen]=useState<string[]>([])
  const [error,setError]=useState('')
  const [busy,setBusy]=useState(false)
  const grouped=tables.some(t=>t.mainTable===source.id)
  function reason(table:FloorTable) {
    if(table.id===source.id) return 'Bàn nguồn'
    if(mode==='move') return table.state!=='TRONG'?'Bàn không trống':table.seats<(source.guests??0)?'Không đủ chỗ':''
    return table.state!=='CO_KHACH'||!table.orderId?'Bàn chưa có order mở':tables.some(t=>t.mainTable===table.id)?'Đang là bàn chính':''
  }
  async function submit() {
    setBusy(true);setError('')
    try {
      await post(`/orders/${source.orderId}/${mode}`,mode==='move'?{tableId:chosen[0]}:{orders:chosen.map(id=>tables.find(t=>t.id===id)?.orderId)})
      saved(mode==='move'?`Đã chuyển ${source.id} sang ${chosen[0]}.`:`Đã gộp ${chosen.join(', ')} vào ${source.id}.`)
    } catch(failure){setError(errorMessage(failure))}
    finally{setBusy(false)}
  }
  return <Dialog wide close={close} title={`${mode==='move'?'Chuyển bàn':'Gộp bàn'} · ${source.id} (${source.guests??0} khách)`}>
    <div className="area-tabs"><button type="button" className={mode==='move'?'selected':''} disabled={grouped} onClick={()=>{setMode('move');setChosen([])}}>Chuyển bàn</button>
      <button type="button" className={mode==='merge'?'selected':''} onClick={()=>{setMode('merge');setChosen([])}}>Gộp bàn</button></div>
    <div className="table-grid">{tables.map(t=><button type="button" className={`table-tile ${chosen.includes(t.id)?'tile-selected':''}`} key={t.id} disabled={!!reason(t)||busy}
      aria-pressed={chosen.includes(t.id)} onClick={()=>setChosen(current=>mode==='move'?[t.id]:current.includes(t.id)?current.filter(id=>id!==t.id):[...current,t.id])}>
      <strong>{t.id}</strong><TableBadge state={t.state}/><small>{t.seats} chỗ{reason(t)?` · ${reason(t)}`:''}</small></button>)}</div>
    {error&&<Feedback notice={{tone:'error',text:error}}/>}
    <div className="button-row dialog-actions"><span>{chosen.length?`Đã chọn ${chosen.join(', ')}`:'Chọn bàn trên sơ đồ'}</span><button className="button primary" onClick={submit} disabled={busy||!chosen.length}>Xác nhận {mode==='move'?'chuyển':'gộp'}</button></div>
  </Dialog>
}
