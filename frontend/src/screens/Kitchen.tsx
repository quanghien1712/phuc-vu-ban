import { Check, ChefHat, Clock3, Play, Timer, Utensils } from 'lucide-react'
import { useState } from 'react'
import { errorMessage, post, useResource } from '../api'
import { commandId } from '../local'
import type { Notice, useOutbox } from '../local'
import { time } from '../model'
import type { Line } from '../model'
import { Dialog, Empty, Feedback, LineBadge, Loading, PageHeading } from '../ui'
import { ReasonDialog } from './Requests'

const columns = [
  { state: 'CHO', label: 'Chờ làm', icon: Clock3 },
  { state: 'DANG_LAM', label: 'Đang làm', icon: Timer },
  { state: 'XONG', label: 'Chờ giao', icon: Check },
] as const

type Props = { revision: number; connected: boolean; notify: (notice: Notice) => void; outbox: ReturnType<typeof useOutbox>; refresh:()=>void }
type Stock = { id:string; name:string; area:string; soldOut:boolean }

export function Kitchen({ revision, connected, notify, outbox,refresh }: Props) {
  const data = useResource<Line[]>('/kitchen', revision)
  const lines = data?.data ?? []
  const [table, setTable] = useState('')
  const [area,setArea]=useState('')
  const [stockOpen,setStockOpen]=useState(false)
  const [historyOpen,setHistoryOpen]=useState(false)
  const [stockBusy,setStockBusy]=useState<string|null>(null)
  const [stockError,setStockError]=useState('')
  const [soldOut,setSoldOut]=useState<Stock|null>(null)
  const [shortage,setShortage]=useState<Line|null>(null)
  const stock=useResource<Stock[]>(stockOpen?'/stock':null,revision)
  const history=useResource<Line[]>(historyOpen?'/kitchen?history=true':null,revision)
  const [busy, setBusy] = useState<number | null>(null)
  const tableIds = [...new Set(lines.map(line => line.tableId))].sort()
  const visible = lines.filter(line => (!table || line.tableId === table)&&(!area||line.area===area))

  async function cook(line: Line, action: 'START' | 'FINISH') {
    setBusy(line.id)
    const id = commandId()
    try { await outbox.enqueue({ key: `cook:${id}`, path: `/kitchen/orders/${line.orderId}/lines/${line.id}/cook`, body: { id, action }, kind: 'cook' }) }
    catch { notify({ tone: 'error', text: 'Không lưu được thao tác trên thiết bị. Hãy thử lại.' }) }
    finally { setBusy(null) }
  }

  async function updateStock(item:Stock,reason='') {
    setStockBusy(item.id);setStockError('')
    try {await post(`/stock/${item.id}`,{soldOut:!item.soldOut,reason});setSoldOut(null);refresh()}
    catch(error){setStockError(errorMessage(error))}
    finally{setStockBusy(null)}
  }

  async function reportShortage(reason:string) {
    if(!shortage)return
    setStockBusy(String(shortage.id));setStockError('')
    try {const id=await post<number>(`/kitchen/orders/${shortage.orderId}/lines/${shortage.id}/shortage`,{reason});
      notify({tone:'success',text:`Đã báo quản lý YC-${id}.`});setShortage(null);refresh()}
    catch(error){setStockError(errorMessage(error))}
    finally{setStockBusy(null)}
  }

  return <>
    <PageHeading title="Danh sách bếp" actions={<><label className="compact-select">Khu vực <select value={area} onChange={event=>setArea(event.target.value)}><option value="">Tất cả</option>{['A','B','C','D'].map(a=><option key={a}>{a}</option>)}</select></label>
      <label className="compact-select">Bàn <select value={table} onChange={event => setTable(event.target.value)}>
      <option value="">Tất cả bàn</option>{[...new Set([...tableIds, ...(table ? [table] : [])])].map(id => <option key={id}>{id}</option>)}
    </select></label><button className="button secondary" onClick={()=>setStockOpen(true)}>Báo hết / Mở lại món</button><button className="button secondary" onClick={()=>setHistoryOpen(true)}>Lịch sử xử lý</button></>}>Xử lý món theo thứ tự gửi và báo cho phục vụ khi món đã xong.</PageHeading>
    {!connected && <Feedback notice={{ tone: 'warning', text: 'Đang kết nối lại. Hãy đợi danh sách bếp cập nhật trước khi thao tác.' }} />}
    {data?.error && <Feedback notice={{ tone: 'error', text: data.error }} />}
    {!data?.data && !data?.error && <Loading />}
    <div className="kitchen-board">{columns.map(column => {
      const items = visible.filter(line => line.state === column.state)
      return <section className={`kitchen-column kitchen-${column.state.toLowerCase()}`} key={column.state} aria-label={column.label}>
        <div className="kitchen-heading"><span><column.icon size={19} /><h2>{column.label}</h2></span><b>{items.length}</b></div>
        {items.length === 0 && <Empty title="Chưa có món" icon={<ChefHat size={23} />} />}
        {items.map(line => {
          const pending = outbox.pending.some(item => item.path === `/kitchen/orders/${line.orderId}/lines/${line.id}/cook`)
          const disabled = !connected || !!data?.error || pending || busy !== null
          return <article className="kitchen-ticket" key={line.id}>
            <div className="ticket-top"><span className="table-label">Bàn {line.tableId}</span><span><Clock3 size={14} /> {time(line.addedAt)}</span></div>
            <div className="ticket-main"><b>{line.quantity}×</b><h3>{line.name}</h3></div>
            {line.note && <p className="ticket-note">{line.note}</p>}
            {line.pendingCancellation&&<p className="ticket-note">Có yêu cầu hủy đang chờ quản lý.</p>}
            {pending && <p className="help-text">Đang xác nhận với máy chủ…</p>}
            {line.state === 'CHO' && <button type="button" className="button secondary full" disabled={disabled} onClick={() => cook(line, 'START')}><Play size={16} /> Bắt đầu làm</button>}
            {line.state === 'DANG_LAM' && <><button type="button" className="button primary full" disabled={disabled} onClick={() => cook(line, 'FINISH')}><Check size={17} /> Hoàn tất</button>
              <button type="button" className="text-button" disabled={disabled} onClick={()=>{setStockError('');setShortage(line)}}>Báo thiếu nguyên liệu</button></>}
            {line.state === 'XONG' && <div className="ticket-ready"><Utensils size={16} /> Phục vụ sẽ xác nhận giao</div>}
          </article>
        })}
      </section>
    })}</div>
    {stockOpen&&<Dialog title="Báo hết / Mở lại món" close={()=>setStockOpen(false)} wide>
      {(stockError||stock?.error)&&<Feedback notice={{tone:'error',text:stockError||stock?.error||''}}/>}
      <div className="ops-scroll"><table className="ops-table"><thead><tr><th>Món</th><th>Danh mục</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>
      {stock?.data?.map(item=><tr key={item.id}><td>{item.name}</td><td>{item.area}</td><td>{item.soldOut?'Hết món':'Đang bán'}</td>
        <td><button className="button secondary" disabled={stockBusy!==null} onClick={()=>{if(item.soldOut)void updateStock(item);else{setStockError('');setSoldOut(item)}}}>{item.soldOut?'Mở lại':'Báo hết'}</button></td></tr>)}</tbody></table></div></Dialog>}
    {soldOut&&<ReasonDialog title={`Báo hết · ${soldOut.name}`} close={()=>setSoldOut(null)} submit={reason=>updateStock(soldOut,reason)} busy={stockBusy!==null} error={stockError}/>}
    {shortage&&<ReasonDialog title={`Thiếu nguyên liệu · ${shortage.name}`} close={()=>setShortage(null)} submit={reportShortage} busy={stockBusy!==null} error={stockError}/>}
    {historyOpen&&<Dialog title="Lịch sử hủy và hết món" close={()=>setHistoryOpen(false)} wide>
      {history?.error&&<Feedback notice={{tone:'error',text:history.error}}/>}
      {!history?.data?.length&&<Empty title="Chưa có dòng món đã hủy hoặc hết"/>}
      <div className="ops-list">{history?.data?.map(line=><div className="queue-row" key={line.id}><span><strong>{line.quantity} × {line.name}</strong>
        <small>Bàn {line.tableId} · {time(line.addedAt)}</small></span><LineBadge state={line.state}/></div>)}</div>
    </Dialog>}
  </>
}
