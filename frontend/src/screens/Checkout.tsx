import { Banknote, CheckCircle2, ChevronRight, CircleDollarSign, Clock3, Printer, ReceiptText, RotateCw, UsersRound } from 'lucide-react'
import { useEffect, useState } from 'react'
import { QRCodeSVG } from 'qrcode.react'
import { ApiError, errorMessage, get, post, useResource } from '../api'
import type { Notice } from '../local'
import { billCode, date, money, orderCode, requestState, time } from '../model'
import type { Bill, BillSummary, FloorTable, PaidBill, Request } from '../model'
import { Empty, Feedback, Loading, PageHeading, TableBadge } from '../ui'
import { ReasonDialog } from './Requests'

type Props = { revision: number; refresh: () => void; history: boolean; notify: (notice: Notice) => void; canCollect:boolean }
type Method='cash'|'transfer'|'mixed'
type Action='cancel'|'walkout'|'close'|'withdraw'
type Company={taxId:string;company:string;address:string;email:string}
const companyFields=[['taxId','Mã số thuế'],['company','Tên doanh nghiệp'],['address','Địa chỉ'],['email','Email nhận hóa đơn']] as const

export function Checkout({ revision, refresh, history, notify, canCollect }: Props) {
  const waiting = useResource<FloorTable[]>(history ? null : '/checkout', revision)
  const receipts = useResource<BillSummary[]>(history ? '/invoices' : null, revision)
  const [bill, setBill] = useState<Bill | null>(null)
  const [tendered, setTendered] = useState('')
  const [paidChange, setPaidChange] = useState(0)
  const [copy, setCopy] = useState(history)
  const [busy, setBusy] = useState(false)
  const [stale, setStale] = useState(false)
  const [selectedOrder,setSelectedOrder]=useState<number|null>(null)
  const [notBillable,setNotBillable]=useState(false)
  const [method,setMethod]=useState<Method>('cash')
  const [transferInput,setTransferInput]=useState('')
  const [confirmed,setConfirmed]=useState(false)
  const [promotion,setPromotion]=useState('')
  const [einvoice,setEinvoice]=useState(false)
  const [company,setCompany]=useState<Company>({taxId:'',company:'',address:'',email:''})
  const [action,setAction]=useState<Action|null>(null)
  const [actionError,setActionError]=useState('')
  const paid = bill?.state === 'DA_THANH_TOAN'
  const draft=bill?.state==='TAM_TINH'
  const canceled=bill?.state==='DA_HUY'
  const amount = Number(tendered)
  const transfer=method==='cash'?0:method==='transfer'?bill?.total??0:Number(transferInput)
  const cashDue=(bill?.total??0)-transfer
  const canPay=!!bill && draft && ((method==='cash'&&cashDue>0)||(method==='transfer'&&transfer>0)||(method==='mixed'&&transfer>0&&cashDue>0))
    && amount>=cashDue && (transfer===0||confirmed) && (!einvoice||Object.values(company).every(value=>value.trim()))
  const payment=useResource<{bin:string;account:string}>('/payment-settings',revision)?.data
  const live=useResource<Bill>(canCollect&&draft?`/invoices/${bill?.id}/draft`:null,revision)
  const requests=useResource<Request[]>(bill?`/requests?orderId=${bill.orderId}`:null,revision)?.data??[]
  const discountRequest=requests.find(r=>r.invoiceId===bill?.id&&r.kind==='GIAM_GIA'&&r.state==='CHO_DUYET')

  useEffect(()=>{if(live?.data) setBill(live.data)},[live?.data])
  useEffect(()=>{setConfirmed(false)},[bill?.total])

  async function fetchBill(orderId: number) {
    setBusy(true); setStale(false);setSelectedOrder(orderId);setNotBillable(false)
    try {
      setBill(await post<Bill>(`/orders/${orderId}/invoice`))
      setTendered(''); setCopy(false);setConfirmed(false);setMethod('cash');setTransferInput('');setEinvoice(false)
    } catch (error) {
      setBill(null);setNotBillable(error instanceof ApiError&&error.code==='NO_BILLABLE_ITEMS')
      notify({ tone: 'error', text: errorMessage(error) }); refresh()
    }
    finally { setBusy(false) }
  }

  async function openReceipt(id: number) {
    setBusy(true)
    try { setBill(await get<Bill>(`/invoices/${id}`)); setPaidChange(0); setCopy(true) }
    catch (error) { notify({ tone: 'error', text: errorMessage(error) }) }
    finally { setBusy(false) }
  }

  async function collect() {
    if (!bill || !canPay || stale || discountRequest) return
    setBusy(true)
    try {
      const result = await post<PaidBill>(`/invoices/${bill.id}/collect`, { revision: bill.revision, tendered: method==='transfer'?0:amount,
        transfer,confirmedTransfer:confirmed,...(einvoice?company:{}) })
      setBill(result.bill); setPaidChange(result.change); refresh()
      notify({ tone: 'success', text: `Đã thu ${money(result.bill.total)} cho bàn ${result.bill.tableId}.` })
    } catch (error) {
      if (!(error instanceof ApiError) || error.code === 'INVOICE_ALREADY_PAID') {
        try {
          const saved = await get<Bill>(`/invoices/${bill.id}`)
          setBill(saved); setCopy(true); setPaidChange(0); refresh()
          notify({ tone: 'success', text: 'Hóa đơn đã thu và được lưu. Kết quả hiển thị từ lịch sử giao dịch.' })
          return
        } catch { /* Check the quote or try the receipt again after reconnecting. */ }
      }
      if (!(error instanceof ApiError) || error.status === 409) setStale(true)
      notify({ tone: 'error', text: error instanceof ApiError ? errorMessage(error) :
        'Chưa xác nhận được kết quả. Kiểm tra hàng chờ và lịch sử hóa đơn trước khi thu lại.' })
      refresh()
    } finally { setBusy(false) }
  }

  async function discount(code:string) {
    if(!bill)return
    setBusy(true)
    try {const result=await post<{bill:Bill;requestId:number|null}>(`/invoices/${bill.id}/discount`,{code});setBill(result.bill);setConfirmed(false);setStale(false);refresh();
      notify({tone:'success',text:result.requestId?`Đã gửi YC-${result.requestId} duyệt giảm giá.`:code?'Đã áp dụng mã ưu đãi.':'Đã bỏ mã ưu đãi.'})}
    catch(error){notify({tone:'error',text:errorMessage(error)})}
    finally{setBusy(false)}
  }

  async function reasonAction(reason:string) {
    setBusy(true);setActionError('')
    try {
      if(action==='cancel'&&bill) await post(`/invoices/${bill.id}/cancel-request`,{reason})
      if(action==='withdraw'&&discountRequest) await post(`/requests/${discountRequest.id}/withdraw`,{reason})
      if((action==='walkout'||action==='close')&&selectedOrder!==null) await post(`/orders/${selectedOrder}/close-request`,{reason,walkedOut:action==='walkout'})
      setAction(null);refresh();notify({tone:'success',text:action==='withdraw'?'Đã rút yêu cầu giảm giá.':'Đã gửi yêu cầu cho quản lý.'})
    }catch(error){setActionError(errorMessage(error))}
    finally{setBusy(false)}
  }

  async function reopen() {
    if(!bill)return
    setBusy(true)
    try{await post(`/orders/${bill.orderId}/reopen`);setBill(null);setSelectedOrder(null);refresh();notify({tone:'success',text:'Đã chuyển bàn về phục vụ.'})}
    catch(error){notify({tone:'error',text:errorMessage(error)})}
    finally{setBusy(false)}
  }

  async function replace() {
    if(!bill)return
    setBusy(true)
    try{setBill(await post<Bill>(`/invoices/${bill.id}/replacement`));setCopy(false);setStale(false);setTendered('');setTransferInput('');setConfirmed(false);setMethod('cash');refresh()}
    catch(error){notify({tone:'error',text:errorMessage(error)})}
    finally{setBusy(false)}
  }

  function print() {
    window.print()
    if (paid||canceled) setCopy(true)
  }

  const request = history ? receipts : waiting
  return <>
    <PageHeading title={history ? 'Lịch sử hóa đơn' : 'Thanh toán'}>
      {history ? 'Mở hóa đơn đã thu để đối chiếu hoặc in lại.' : 'Chọn bàn đang chờ để lập tạm tính và xác nhận thu tiền.'}
    </PageHeading>
    {request?.error && <Feedback notice={{ tone: 'error', text: request.error }} />}
    <div className="checkout-layout finance-layout"><section className="panel checkout-queue" aria-label={history ? 'Hóa đơn đã thu' : 'Bàn chờ thanh toán'}>
      <div className="panel-heading"><h2>{history ? 'Hóa đơn đã thu' : 'Bàn chờ thanh toán'}</h2><span className="small-count">{request?.data?.length ?? 0}</span></div>
      {!request?.data && !request?.error && <Loading />}
      {request?.data?.length === 0 && <Empty title={history ? 'Chưa có hóa đơn đã thu' : 'Chưa có bàn chờ thanh toán'} icon={<ReceiptText size={24} />} />}
      <div className="queue-list">{history
        ? receipts?.data?.map(item => <button className={`queue-row ${bill?.id === item.id ? 'queue-selected' : ''}`} type="button" key={item.id}
          onClick={() => openReceipt(item.id)} disabled={busy}>
          <span className="queue-icon"><ReceiptText size={19} /></span><span><strong>{billCode(item.id)} · {item.tableId}</strong><small>{date(item.paidAt)} · {time(item.paidAt)}{item.state==='DA_HUY'?' · Đã hủy':''}</small></span>
          <b>{money(item.total)}</b><ChevronRight size={16} />
        </button>)
        : waiting?.data?.map(table => <button className={`queue-row ${bill?.orderId === table.orderId ? 'queue-selected' : ''}`} type="button" key={table.id}
          aria-label={`Bàn ${table.id}, ${table.areaName}, ${table.guests ?? table.seats} khách`}
          onClick={() => table.orderId !== null && fetchBill(table.orderId)} disabled={busy || table.orderId === null}>
          <span className="queue-icon"><CircleDollarSign size={20} /></span><span><strong>Bàn {table.id}</strong><small>{table.areaName} · {table.guests ?? table.seats} khách</small></span>
          <ChevronRight size={16} />
        </button>)}
      </div>
    </section>
    <section className={`panel bill-panel ${bill?'finance-detail':''}`} aria-label="Chi tiết hóa đơn">
      {!bill ? <><Empty title={busy ? 'Đang tải hóa đơn' : notBillable?'Order không có món tính tiền':history ? 'Chọn hóa đơn để xem chi tiết' : 'Chọn bàn để lập tạm tính'} icon={<ReceiptText size={25} />} />
        {canCollect&&notBillable&&<button className="button secondary" onClick={()=>{setActionError('');setAction('close')}}>Yêu cầu đóng không thu tiền</button>}</> : <>
        <div className="bill-heading"><div><h2>{billCode(bill.id)}</h2><span>Bàn {bill.tableId} · {orderCode(bill.orderId)}</span></div>
          {paid ? <span className="status status-trong"><CheckCircle2 size={15} /> Đã thanh toán</span> : canceled?<span className="status status-da_huy">Đã hủy</span>:<TableBadge state="CHO_THANH_TOAN" />}</div>
        <div className="bill-meta"><span><UsersRound size={16} /> {bill.guests} khách</span>
          {bill.paidAt && <span><Clock3 size={16} /> {time(bill.paidAt)} · {bill.cashier}</span>}</div>
        <div className="bill-lines"><table><thead><tr><th scope="col">Món đã phục vụ</th><th scope="col">SL</th><th scope="col">Thành tiền</th></tr></thead>
          <tbody>{bill.lines.map(line => <tr key={line.lineId}><td>{line.name}</td><td>{line.quantity}</td><td>{money(line.amount)}</td></tr>)}</tbody></table></div>
        <dl className="data-list bill-totals"><div><dt>Tiền món</dt><dd>{money(bill.subtotal)}</dd></div><div><dt>Phí phục vụ (5%)</dt><dd>{money(bill.serviceFee)}</dd></div>
          {bill.discount > 0 && <div><dt>Giảm giá</dt><dd>−{money(bill.discount)}</dd></div>}<div><dt>VAT (8%)</dt><dd>{money(bill.vat)}</dd></div>
          <div className="grand-total"><dt>{canceled?'Tổng đã hủy':paid ? 'Đã thu' : 'Cần thu'}</dt><dd>{money(bill.total)}</dd></div></dl>
        {draft && canCollect && <div className="payment-controls">
          <h3>Khuyến mãi và thanh toán</h3>
          <div className="promo-row"><label>Mã ưu đãi / voucher<input value={promotion} maxLength={50} onChange={e=>setPromotion(e.target.value)}/></label>
            <button className="button secondary" disabled={busy||!promotion.trim()||!!discountRequest} onClick={()=>discount(promotion)}>Áp dụng</button>
            <button className="text-button" disabled={busy||!!discountRequest} onClick={()=>discount('')}>Bỏ mã</button></div>
          {discountRequest&&<div><p className="help-text">YC-{discountRequest.id} · {requestState[discountRequest.state]} · {money(discountRequest.amount??0)}</p><button className="text-button" onClick={()=>{setActionError('');setAction('withdraw')}}>Rút yêu cầu</button></div>}
          <div className="area-tabs payment-methods">{([['cash','Tiền mặt'],['transfer','VietQR'],['mixed','Kết hợp']] as const).map(([id,label])=><button type="button" key={id} className={method===id?'selected':''}
            onClick={()=>{setMethod(id);setConfirmed(false);setTendered('')}} aria-pressed={method===id}>{label}</button>)}</div>
          {method==='mixed'&&<label>Phần chuyển khoản<input inputMode="numeric" value={transferInput} maxLength={12} onChange={e=>{setTransferInput(e.target.value.replace(/\D/g,''));setConfirmed(false)}}/></label>}
          {method!=='cash'&&transfer>0&&transfer<=bill.total&&<><PaymentQr bill={bill} amount={transfer} settings={payment}/>
            <label className="check-field"><input type="checkbox" checked={confirmed} onChange={e=>setConfirmed(e.target.checked)}/> Xác nhận đã nhận {money(transfer)}</label></>}
          {method!=='transfer'&&<><div className="panel-heading"><h3><Banknote size={20} /> {method==='mixed'?`Tiền mặt ${money(Math.max(0,cashDue))}`:'Tiền mặt'}</h3><button type="button" className="text-button" onClick={() => setTendered(String(Math.max(0,cashDue)))} disabled={busy || stale}>Khách đưa đủ</button></div>
            <label>Tiền khách đưa<input inputMode="numeric" value={tendered} placeholder="0" maxLength={12} disabled={busy || stale} onChange={event => setTendered(event.target.value.replace(/\D/g, ''))} /></label>
            <div className="price-row"><span>{amount >= cashDue ? 'Tiền thừa' : 'Còn thiếu'}</span><strong>{money(Math.abs(amount - cashDue))}</strong></div></>}
          <label className="check-field"><input type="checkbox" checked={einvoice} onChange={e=>setEinvoice(e.target.checked)}/> Xuất hóa đơn điện tử (demo)</label>
          {einvoice&&<div className="form-grid">{companyFields.map(([key,label])=><label key={key}>{label}<input type={key==='email'?'email':'text'} value={company[key]} onChange={e=>setCompany(v=>({...v,[key]:e.target.value}))}/></label>)}</div>}
          <div className="button-row"><button type="button" className="button secondary" onClick={print}><Printer size={17} /> In tạm tính</button>
            {stale ? <button type="button" className="button primary" onClick={() => fetchBill(bill.orderId)} disabled={busy}><RotateCw size={17} /> Tải lại tạm tính</button>
              : <button type="button" className="button primary" onClick={collect} disabled={busy||!canPay||!!discountRequest}><CheckCircle2 size={17} /> Xác nhận thu tiền</button>}</div>
          {!bill.replacementFor&&<div className="button-row"><button className="text-button" onClick={reopen} disabled={busy}>Quay lại phục vụ</button><button className="text-button" onClick={()=>{setActionError('');setAction('walkout')}}>Khách bỏ về</button></div>}
        </div>}
        {(paid||canceled) && <div className="payment-controls"><div className="price-row"><span>Tiền mặt thực thu</span><strong>{money(bill.cash ?? 0)}</strong></div>
          <div className="price-row"><span>Chuyển khoản thực thu</span><strong>{money(bill.transfer??0)}</strong></div>
          {paidChange > 0 && <div className="price-row"><span>Tiền thừa trả khách</span><strong>{money(paidChange)}</strong></div>}
          {bill.company&&<><p>{bill.company} · {bill.taxId} · {bill.email}</p><button className="button secondary" onClick={()=>downloadInvoice(bill)}>Tải XML mô phỏng</button></>}
          <button type="button" className="button primary full" onClick={print}><Printer size={17} /> {copy ? 'In lại hóa đơn' : 'In hóa đơn'}</button>
          {paid&&<button className="button danger" onClick={()=>{setActionError('');setAction('cancel')}}>Đề nghị hủy hóa đơn</button>}
          {canceled&&canCollect&&<button className="button secondary" onClick={replace} disabled={busy}>Lập chứng từ thay thế</button>}</div>}
        <div className="print-receipt" aria-hidden="true">
          <h1>NHÀ HÀNG SEN VIỆT</h1><h2>{canceled?'HÓA ĐƠN ĐÃ HỦY · BẢN SAO':paid ? copy ? 'HÓA ĐƠN THANH TOÁN · BẢN SAO' : 'HÓA ĐƠN THANH TOÁN' : 'PHIẾU TẠM TÍNH'}</h2>
          <p>{billCode(bill.id)} · Bàn {bill.tableId} · {bill.guests} khách</p>
          {bill.paidAt && <p>{date(bill.paidAt)} {time(bill.paidAt)} · {bill.cashier}</p>}
          <table><tbody>{bill.lines.map(line => <tr key={line.lineId}><td>{line.quantity} × {line.name}</td><td>{money(line.amount)}</td></tr>)}</tbody></table>
          <p>Tiền món <b>{money(bill.subtotal)}</b></p><p>Phí phục vụ 5% <b>{money(bill.serviceFee)}</b></p>
          {bill.discount > 0 && <p>Giảm giá <b>−{money(bill.discount)}</b></p>}<p>VAT 8% <b>{money(bill.vat)}</b></p>
          <p><strong>Tổng tiền</strong><b>{money(bill.total)}</b></p>{paid && <><p>Tiền mặt thực thu <b>{money(bill.cash ?? 0)}</b></p><p>Chuyển khoản <b>{money(bill.transfer??0)}</b></p></>}
          {paid&&!!bill.transfer&&<PaymentQr bill={bill} amount={bill.transfer} settings={payment}/>}
          {bill.company&&<p>HĐ điện tử mô phỏng · MST {bill.taxId} · {bill.company} · {bill.address}</p>}
        </div>
      </>}
    </section></div>
    {action&&<ReasonDialog title={action==='cancel'?'Đề nghị hủy hóa đơn':action==='walkout'?'Đề nghị đóng do khách bỏ về':action==='withdraw'?'Rút yêu cầu giảm giá':'Đề nghị đóng không thu tiền'}
      close={()=>setAction(null)} submit={reasonAction} busy={busy} error={actionError}/>}
  </>
}

function PaymentQr({bill,amount,settings}:{bill:Bill;amount:number;settings?:{bin:string;account:string}}) {
  const info=`SENVIET HD${bill.id} ${bill.tableId}`
  const url=settings?.bin&&settings.account?`https://img.vietqr.io/image/${settings.bin}-${settings.account}-qr_only.png?${new URLSearchParams({amount:String(amount),addInfo:info})}`:null
  return <div className="payment-qr">{url?<img alt="VietQR chuyển khoản" src={url} width={116} height={116}/>:<QRCodeSVG value={`SENVIET-DEMO|${amount}|${info}`} size={104} title="QR mô phỏng"/>}
    <div><strong>{money(amount)}</strong><small>{info}</small><small>{url?'VietQR · Đối chiếu sao kê trước khi thu':'QR mô phỏng'}</small></div></div>
}

function downloadInvoice(bill:Bill) {
  const documentXml=document.implementation.createDocument('','HoaDonMoPhong')
  for(const [name,value] of Object.entries({SoHoaDon:billCode(bill.id),MaSoThue:bill.taxId,DoanhNghiep:bill.company,DiaChi:bill.address,Email:bill.email,TongTien:bill.total})) {
    const node=documentXml.createElement(name);node.textContent=String(value??'');documentXml.documentElement.append(node)
  }
  const blob=new Blob([new XMLSerializer().serializeToString(documentXml)],{type:'application/xml;charset=utf-8'})
  const url=URL.createObjectURL(blob);const link=document.createElement('a');link.href=url;link.download=`hoa-don-demo-${bill.id}.xml`;link.click();URL.revokeObjectURL(url)
}
