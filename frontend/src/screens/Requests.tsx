import { useState } from 'react'
import { Check, ClipboardList, X } from 'lucide-react'
import { errorMessage, post, useResource } from '../api'
import type { Notice } from '../local'
import { billCode, money, orderCode, requestKind, requestState, time } from '../model'
import type { Employee, Request } from '../model'
import type { LineState } from '../model'
import { Dialog, Empty, Feedback, LineBadge, PageHeading } from '../ui'

export function Requests({actor,dishes,revision,refresh,notify}:{actor:Employee;dishes?:boolean;revision:number;refresh:()=>void;notify:(notice:Notice)=>void}) {
  const response=useResource<Request[]>('/requests',revision)
  const [selected,setSelected]=useState<number|null>(null)
  const [mode,setMode]=useState<'pending'|'all'>('pending')
  const [decision,setDecision]=useState<boolean|null>(null)
  const [error,setError]=useState('')
  const [busy,setBusy]=useState(false)
  const manager=actor.role==='QUAN_LY'
  const data=(response?.data??[]).filter(r=>(dishes===undefined||(['HUY_MON','MIEN_PHI'].includes(r.kind)===dishes))&&(mode==='all'||r.state==='CHO_DUYET'))
  const request=data.find(r=>r.id===selected)??data[0]
  const context=useResource<{name:string;quantity:number;state:LineState}[]>(manager&&request?`/requests/${request.id}/context`:null,revision)

  async function respond(reason:string) {
    if(!request||decision===null) return
    setBusy(true);setError('')
    try {
      await post(`/requests/${request.id}/${manager?'decision':'withdraw'}`,manager?{reason,approved:decision}:{reason})
      notify({tone:'success',text:`Đã xử lý yêu cầu YC-${request.id}.`});setDecision(null);setMode('all');refresh()
    } catch(failure) {setError(errorMessage(failure));refresh()}
    finally{setBusy(false)}
  }
  return <><PageHeading title={manager?dishes?'Duyệt yêu cầu về món':'Duyệt ngoại lệ thanh toán':'Yêu cầu của tôi'}>
    Theo dõi lý do, người gửi và kết quả xử lý của từng yêu cầu.
  </PageHeading>{response?.error&&<Feedback notice={{tone:'error',text:response.error}}/>}
    <div className="ops-split"><section className="panel ops-panel"><div className="panel-heading"><h2>Danh sách yêu cầu</h2><div className="area-tabs">
      <button className={mode==='pending'?'selected':''} onClick={()=>setMode('pending')}>Chờ duyệt</button><button className={mode==='all'?'selected':''} onClick={()=>setMode('all')}>Tất cả</button></div></div>
      {!data.length&&<Empty title="Chưa có yêu cầu phù hợp" icon={<ClipboardList size={24}/>}/>}
      <div className="ops-list">{data.map(r=><button className={`queue-row ${request?.id===r.id?'queue-selected':''}`} key={r.id} onClick={()=>{setSelected(r.id);setError('')}}>
        <span><strong>{requestKind[r.kind]} · Bàn {r.tableId}</strong><small>YC-{r.id} · {r.requester} · {time(r.created)}</small></span><span className="section-count">{requestState[r.state]}</span></button>)}</div>
    </section><aside className="panel ops-panel">{request?<><h2>YC-{request.id} · {requestKind[request.kind]}</h2><dl className="data-list">
      <div><dt>Order</dt><dd>{orderCode(request.orderId)} · Bàn {request.tableId}</dd></div>
      {request.invoiceId&&<div><dt>Hóa đơn</dt><dd>{billCode(request.invoiceId)}</dd></div>}
      {request.dish&&<div><dt>Món</dt><dd>{request.dish} · {request.quantity}/{request.originalQuantity} phần</dd></div>}
      {request.amount!==null&&<div><dt>{request.kind==='BO_VE'?'Còn phải thu khi gửi':'Mức giảm'}</dt><dd>{money(request.amount)}</dd></div>}
      <div><dt>Người gửi</dt><dd>{request.requester}</dd></div><div><dt>Trạng thái</dt><dd>{requestState[request.state]}</dd></div>
    </dl><div className="workflow-detail"><strong>Lý do đề nghị</strong><p>{request.reason}</p>{request.decision&&<p><strong>{request.decider}</strong> · {request.decision}</p>}</div>
    {manager&&['BO_VE','DONG_KHONG_THU_TIEN','HUY_HOA_DON'].includes(request.kind)&&<div className="workflow-detail"><strong>Món trong order</strong>
      {context?.data?.length===0&&<p>Order chưa có dòng món.</p>}{context?.data?.map((line,index)=><p className="price-row" key={index}><span>{line.quantity} × {line.name}</span><LineBadge state={line.state}/></p>)}</div>}
    {request.state==='CHO_DUYET'&&(manager?<div className="button-row"><button className="button primary" onClick={()=>{setError('');setDecision(true)}}><Check size={17}/> Duyệt</button>
      <button className="button danger" onClick={()=>{setError('');setDecision(false)}}><X size={17}/> Từ chối</button></div>:
      actor.role==='THU_NGAN'&&request.kind==='GIAM_GIA'&&<button className="button secondary" onClick={()=>setDecision(false)}>Rút yêu cầu</button>)}</>:<Empty title="Chọn yêu cầu để xem chi tiết"/>}</aside></div>
    {decision!==null&&request&&<ReasonDialog title={manager?(decision?'Duyệt yêu cầu':'Từ chối yêu cầu'):'Rút yêu cầu'} close={()=>setDecision(null)} submit={respond} busy={busy} error={error}/>}
  </>
}

export function ReasonDialog({title,close,submit,busy,error}:{title:string;close:()=>void;submit:(reason:string)=>void;busy:boolean;error:string}) {
  const [reason,setReason]=useState('')
  return <Dialog title={title} close={close}><form className="workflow-form" onSubmit={e=>{e.preventDefault();submit(reason.trim())}}>
    <label>Lý do<textarea required maxLength={255} value={reason} onChange={e=>setReason(e.target.value)}/></label>
    {error&&<Feedback notice={{tone:'error',text:error}}/>}<button className="button primary" disabled={busy||!reason.trim()}>Xác nhận</button>
  </form></Dialog>
}
