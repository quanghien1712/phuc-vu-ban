import { ArrowLeft, Beef, Check, ChefHat, Coffee, Dessert, Leaf, Minus, Plus, Printer, ReceiptText, Search, Send, Soup, UsersRound, Utensils } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { errorMessage, post, useResource } from '../api'
import { commandId, draftKey, readDraft, saveDraft } from '../local'
import type { CartLine, Notice, useOutbox } from '../local'
import { money, orderCode, requestKind, requestState, searchText, time } from '../model'
import type { Dish, Employee, Line, Order, Request } from '../model'
import { Dialog, Empty, Feedback, LineBadge, Loading, PageHeading, TableBadge } from '../ui'
import { ReasonDialog } from './Requests'

type Props = {
  actor: Employee; id: number; revision: number; refresh: () => void; notify: (notice: Notice) => void
  outbox: ReturnType<typeof useOutbox>; back: () => void; focusSent?: boolean
}
type Slip={id:string;result:{lines:{id:number;quantity:number;name:string;note:string|null}[]}}
const categoryIcons = { DM01: Leaf, DM02: Beef, DM03: Soup, DM04: Leaf, DM05: Coffee, DM06: Dessert }
const blocksPayment = (state: string) => ['CHO', 'DANG_LAM', 'XONG'].includes(state)

export function OrderWorkspace({ actor, id, revision, refresh, notify, outbox, back, focusSent }: Props) {
  const orderRequest = useResource<Order>(`/orders/${id}`, revision)
  const menuRequest = useResource<Dish[]>('/menu', revision)
  const approvals=useResource<Request[]>(`/requests?orderId=${id}`,revision)?.data??[]
  const order = orderRequest?.data
  const menu = menuRequest?.data ?? []
  const [category, setCategory] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [tab, setTab] = useState<'cart' | 'sent'>(focusSent ? 'sent' : 'cart')
  const [draft, setDraft] = useState<CartLine[]>([])
  const [localReady, setLocalReady] = useState(false)
  const [localError, setLocalError] = useState(false)
  const [busy, setBusy] = useState(false)
  const [adjusting,setAdjusting]=useState<Line|null>(null)
  const [replacement,setReplacement]=useState<Line|null>(null)
  const [closing,setClosing]=useState(false)
  const [actionError,setActionError]=useState('')
  const [slipsOpen,setSlipsOpen]=useState(false)
  const [slipId,setSlipId]=useState('')
  const slips=useResource<Slip[]>(slipsOpen?`/orders/${id}/kitchen-slips`:null,revision)
  const slip=slips?.data?.find(item=>item.id===slipId)??slips?.data?.[0]
  const draftRef = useRef<CartLine[]>([])
  const write = useRef<Promise<unknown>>(Promise.resolve())
  const key = draftKey(actor.id, id)
  const queued = outbox.pending.some(item => item.draftKey === key)
  const draftRevision = outbox.draftRevisions[key]

  useEffect(() => {
    let present = true
    readDraft(key).then(value => {
      if (present) { draftRef.current = value ?? []; setDraft(draftRef.current); setLocalReady(true); setLocalError(false) }
    }).catch(() => { if (present) setLocalError(true) })
    return () => { present = false }
  }, [key, draftRevision])

  function edit(update: (previous: CartLine[]) => CartLine[]) {
    const next = update(draftRef.current)
    draftRef.current = next; setDraft(next)
    write.current = write.current.catch(() => {}).then(() => saveDraft(key, next)).then(() => setLocalError(false)).catch(error => {
      setLocalError(true)
      throw error
    })
    void write.current.catch(() => {})
  }

  function add(dishId: string, relate=false) {
    const replacing=relate?replacement:null
    if(replacing&&draftRef.current.some(line=>line.dishId===dishId)){
      notify({tone:'warning',text:'Hãy gửi lượt hiện tại trước khi thêm món thay thế trùng món.'});return
    }
    edit(current => {
      const previous = current.find(line => line.dishId === dishId)
      if (!previous) return current.length >= 40 ? current : [...current, { dishId, quantity: replacing?.quantity??1, note: '', ...(replacing?{replaces:replacing.id}:{}) }]
      return current.map(line => line.dishId === dishId ? { ...line, quantity: Math.min(99, line.quantity + 1) } : line)
    })
    if(replacing)setReplacement(null)
    setTab('cart')
  }

  function decrease(dishId: string) {
    edit(current => current.map(line => line.dishId === dishId ? { ...line, quantity: line.quantity - 1 } : line).filter(line => line.quantity > 0))
  }

  async function send() {
    if (draftRef.current.length === 0 || queued) return
    setBusy(true)
    try {
      await write.current
      const command = commandId()
      await outbox.enqueue({ key: `send:${actor.id}:${id}`, path: `/orders/${id}/send`, kind: 'send', draftKey: key,
        body: { id: command, lines: draftRef.current } })
      setTab('sent')
    } catch { notify({ tone: 'error', text: 'Không lưu được lượt gửi trên thiết bị. Hãy kiểm tra bộ nhớ và thử lại.' }) }
    finally { setBusy(false) }
  }

  async function orderAction(path: string, success: string) {
    setBusy(true)
    try { await post(path); notify({ tone: 'success', text: success }); refresh() }
    catch (error) { notify({ tone: 'error', text: errorMessage(error) }); refresh() }
    finally { setBusy(false) }
  }

  async function adjust(line:Line, quantity:number, reason:string) {
    setActionError('');setBusy(true)
    const command=commandId()
    try {
      await outbox.enqueue({key:`adjust:${actor.id}:${line.id}`,path:`/orders/${id}/lines/${line.id}/adjust`,kind:'adjust',
        body:{id:command,quantity,reason,complimentary:line.state==='XONG'||line.state==='DA_PHUC_VU'}})
      setAdjusting(null)
    } catch {setActionError('Không lưu được yêu cầu trên thiết bị hoặc dòng món đang có thao tác chờ.')}
    finally {setBusy(false)}
  }

  async function closeEmpty(reason:string) {
    setBusy(true);setActionError('')
    try {const request=await post<number>(`/orders/${id}/close-request`,{reason,walkedOut:false});setClosing(false);refresh();notify({tone:'success',text:`Đã gửi YC-${request}.`})}
    catch(error){setActionError(errorMessage(error))}
    finally{setBusy(false)}
  }

  if (!order) return <><button type="button" className="text-button back-button" onClick={back}><ArrowLeft size={17} /> Sơ đồ bàn</button>
    {orderRequest?.error ? <Feedback notice={{ tone: 'error', text: orderRequest.error }} /> : <Loading />}</>

  const editable = order.state === 'DANG_MO' && order.tableState === 'CO_KHACH'
  const canEditCart = editable && localReady && !busy && !queued
  const shown = menu.filter(dish => (!category || dish.category === category) &&
    (!query || searchText(`${dish.name} ${dish.id}`).includes(searchText(query.trim()))))
  const categories = Array.from(new Map(menu.map(dish => [dish.category, dish.categoryName])))
  const subtotal = draft.reduce((sum, line) => sum + (menu.find(dish => dish.id === line.dishId)?.price ?? 0) * line.quantity, 0)
  const ready = order.lines.filter(line => line.state === 'XONG').length
  const blocked = order.lines.filter(line => blocksPayment(line.state)).length
  const blockedReason = queued ? 'Đang đợi phản hồi của lượt gửi bếp.' : draft.length > 0 ? 'Hãy gửi hoặc bỏ món trong lượt đang chọn.'
    : order.lines.length === 0 ? 'Order chưa có món để thanh toán.' : blocked > 0 ? `${blocked} dòng món chưa phục vụ xong.` : null

  return <>
    <button type="button" className="text-button back-button" onClick={back}><ArrowLeft size={17} /> Sơ đồ bàn</button>
    <PageHeading title={`Bàn ${order.tableId}`} actions={<TableBadge state={order.tableState} />}>
      <span className="inline-detail">{orderCode(order.id)} <span>·</span> <UsersRound size={15} /> {order.guests} khách <span>·</span> Mở lúc {time(order.openedAt)}</span>
    </PageHeading>
    {orderRequest?.error && <Feedback notice={{ tone: 'warning', text: orderRequest.error }} />}
    {queued && <Feedback notice={{ tone: 'warning', text: 'Lượt gửi đã lưu trên thiết bị. Hệ thống sẽ tự gửi lại khi có kết nối.' }} />}
    {replacement&&<Feedback notice={{tone:'warning',text:`Chọn món để thay cho ${replacement.name}.`}} dismiss={()=>setReplacement(null)}/>}
    <div className="order-layout">
      <section className="panel menu-panel" aria-label="Thực đơn">
        <div className="panel-heading"><h2>Thực đơn</h2><label className="search-field"><Search size={17} />
          <input value={query} onChange={event => setQuery(event.target.value)} placeholder="Tìm tên hoặc mã món" aria-label="Tìm món" /></label></div>
        <div className="menu-filters area-tabs"><button type="button" className={category === null ? 'selected' : ''} aria-pressed={category === null} onClick={() => setCategory(null)}>Tất cả</button>
          {categories.map(([code, name]) => <button type="button" key={code} className={category === code ? 'selected' : ''}
            aria-pressed={category === code} onClick={() => setCategory(code)}>{name}</button>)}</div>
        {menuRequest?.error && <Feedback notice={{ tone: 'error', text: menuRequest.error }} />}
        {!menuRequest?.data && !menuRequest?.error && <Loading />}
        <div className="menu-grid">{shown.map(dish => {
          const Icon = categoryIcons[dish.category as keyof typeof categoryIcons] ?? Utensils
          return <article className="dish-card" key={dish.id}><span className={`dish-icon dish-${dish.category.toLowerCase()}`}><Icon size={22} /></span>
            <div><strong>{dish.name}</strong><span>{dish.id} · {dish.unit}</span><b>{money(dish.price)}</b></div>
            {dish.available ? <button type="button" className="add-button" aria-label={`Thêm ${dish.name}`} disabled={!canEditCart} onClick={() => add(dish.id,true)}><Plus size={18} /></button>
              : <span className="unavailable">Hết món</span>}</article>
        })}</div>
        {menuRequest?.data && shown.length === 0 && <Empty title="Không tìm thấy món" icon={<Search size={23} />} />}
      </section>
      <aside className="panel order-panel" aria-label="Chi tiết order">
        <div className="panel-heading"><h2>Chi tiết order</h2><ReceiptText size={20} /></div>
        <div className="segmented"><button type="button" aria-pressed={tab === 'cart'} className={tab === 'cart' ? 'selected' : ''} onClick={() => setTab('cart')}>Lượt mới <b>{draft.length}</b></button>
          <button type="button" aria-pressed={tab === 'sent'} className={tab === 'sent' ? 'selected' : ''} onClick={() => setTab('sent')}>Đã gửi <b>{order.lines.length}</b>{ready > 0 && <i title={`${ready} món chờ giao`} />}</button></div>
        {tab==='sent'&&order.lines.length>0&&<button className="text-button" onClick={()=>setSlipsOpen(true)}><Printer size={16}/> Phiếu bếp dự phòng</button>}
        {localError && <Feedback notice={{ tone: 'error', text: 'Không lưu được bản nháp trên thiết bị. Hãy kiểm tra quyền lưu trữ trước khi gửi.' }} />}
        {tab === 'cart' ? <>
          {draft.length === 0 && <Empty title="Chưa chọn món" icon={<ChefHat size={24} />}>Thêm món từ thực đơn để gửi bếp.</Empty>}
          <div className="cart-list">{draft.map(line => {
            const dish = menu.find(item => item.id === line.dishId)
            const name = dish?.name ?? line.dishId
            return <article key={line.dishId} className="cart-line"><div><strong>{name}</strong><span>{dish ? money(dish.price * line.quantity) : 'Đang tải giá'}</span></div>
              <div className="stepper"><button type="button" disabled={!canEditCart} onClick={() => decrease(line.dishId)} aria-label={`Giảm ${name}`}><Minus size={15} /></button>
                <output>{line.quantity}</output><button type="button" disabled={!canEditCart || line.quantity >= 99} onClick={() => add(line.dishId)} aria-label={`Tăng ${name}`}><Plus size={15} /></button></div>
              <input className="note-input" maxLength={255} value={line.note} disabled={!canEditCart} placeholder="Ghi chú cho bếp" aria-label={`Ghi chú ${name}`}
                onChange={event => edit(current => current.map(item => item.dishId === line.dishId ? { ...item, note: event.target.value } : item))} />
            </article>
          })}</div>
          <div className="order-footer"><div className="price-row"><span>Tiền món lượt này</span><strong>{money(subtotal)}</strong></div>
            <button type="button" className="button primary full" disabled={!canEditCart || !draft.length || localError} onClick={send}><Send size={17} /> Gửi bếp</button></div>
        </> : <>
          {!order.lines.length && <Empty title="Chưa gửi món nào" icon={<Utensils size={24} />} />}
          <div className="sent-list">{[...order.lines].sort((a, b) => Number(b.state === 'XONG') - Number(a.state === 'XONG')).map(line => <article key={line.id} className="sent-line">
            <div className="sent-line-head"><span className="quantity-label">{line.quantity}×</span><strong>{line.name}</strong></div>
            {line.note && <p>{line.note}</p>}<div className="sent-line-foot"><LineBadge state={line.state} />
              {line.state === 'XONG' && <button type="button" className="button secondary compact" disabled={busy || !editable}
                onClick={() => orderAction(`/orders/${id}/lines/${line.id}/deliver`, `Đã giao ${line.name}.`)}><Check size={16} /> Đã giao</button>}</div>
            {editable&&(['CHO','DANG_LAM','XONG','DA_PHUC_VU'].includes(line.state)?<button type="button" className="text-button" disabled={busy||approvals.some(r=>r.lineId===line.id&&r.state==='CHO_DUYET')}
              onClick={()=>{setActionError('');setAdjusting(line)}}>{line.state==='CHO'||line.state==='DANG_LAM'?'Hủy / Đổi món':'Đề nghị miễn phí'}</button>:
              <button type="button" className="text-button" onClick={()=>setReplacement(line)}>Chọn món thay thế</button>)}
            {approvals.filter(r=>r.lineId===line.id).map(r=><p key={r.id}>YC-{r.id} · {requestKind[r.kind]} · {requestState[r.state]}{r.decision?` · ${r.decision}`:''}</p>)}
          </article>)}</div>
          {editable && <div className="order-footer">
            {blockedReason && <p className="help-text">{blockedReason}</p>}
            <button type="button" className="button primary full" disabled={busy || blockedReason !== null}
              onClick={() => orderAction(`/orders/${id}/request-payment`, `Đã chuyển bàn ${order.tableId} sang chờ thanh toán.`)}><ReceiptText size={17} /> Yêu cầu thanh toán</button>
            {order.lines.length===0&&<button type="button" className="button secondary full" onClick={()=>{setActionError('');setClosing(true)}}>Đề nghị đóng order rỗng</button>}
          </div>}
        </>}
      </aside>
    </div>
    {adjusting&&<LineDialog line={adjusting} error={actionError} busy={busy} close={()=>setAdjusting(null)} submit={(quantity,reason)=>adjust(adjusting,quantity,reason)}/>}
    {closing&&<ReasonDialog title="Đề nghị đóng order rỗng" close={()=>setClosing(false)} submit={closeEmpty} busy={busy} error={actionError}/>}
    {slipsOpen&&<Dialog title="Phiếu bếp dự phòng" close={()=>setSlipsOpen(false)}>
      {slips?.error&&<Feedback notice={{tone:'error',text:slips.error}}/>}
      {!slip&&<Empty title="Chưa có lượt gửi đã lưu của tài khoản này"/>}
      {slip&&<><label className="no-print">Lượt gọi món<select value={slip.id} onChange={e=>setSlipId(e.target.value)}>{slips?.data?.map(item=><option key={item.id} value={item.id}>{item.id.slice(0,8)} · {item.result.lines.length} món</option>)}</select></label>
        <article className="kitchen-slip"><h3>PHIẾU BẾP DỰ PHÒNG</h3><p>Bàn {order.tableId} · {orderCode(order.id)}</p><p>Mã lượt {slip.id}</p>
          {slip.result.lines.map(line=><p key={line.id}>{line.quantity} × {line.name}{line.note?` · ${line.note}`:''}</p>)}</article>
        <button className="button primary no-print" onClick={()=>window.print()}><Printer size={16}/> In phiếu</button></>}
    </Dialog>}
  </>
}

function LineDialog({line,error,busy,close,submit}:{line:Line;error:string;busy:boolean;close:()=>void;submit:(quantity:number,reason:string)=>void}) {
  const [quantity,setQuantity]=useState(line.quantity)
  const [reason,setReason]=useState('')
  return <Dialog title={line.state==='XONG'||line.state==='DA_PHUC_VU'?'Đề nghị miễn phí món':'Hủy / Đổi món'} close={close}>
    <form className="workflow-form" onSubmit={e=>{e.preventDefault();submit(quantity,reason.trim())}}><strong>{line.name} · Bàn {line.tableId}</strong><LineBadge state={line.state}/>
      <label>Số lượng xử lý<input type="number" min={1} max={line.quantity} required value={quantity} onChange={e=>setQuantity(Number(e.target.value))}/></label>
      <label>Lý do<textarea required maxLength={255} value={reason} onChange={e=>setReason(e.target.value)}/></label>
      <p className="help-text">{line.state==='CHO'?'Có thể chọn món khác sau khi hủy.':'Quản lý sẽ xem lý do và quyết định.'}</p>
      {error&&<Feedback notice={{tone:'error',text:error}}/>}<button className="button primary" disabled={busy||!reason.trim()}>{line.state==='CHO'?'Hủy món':'Gửi quản lý duyệt'}</button>
    </form></Dialog>
}
