import { useState } from 'react'
import type { FormEvent } from 'react'
import { Armchair, Plus, Search } from 'lucide-react'
import { errorMessage, post, useResource } from '../api'
import type { Notice } from '../local'
import { money, restaurantDay, roles, searchText } from '../model'
import type { Role, TableState } from '../model'
import { Empty, Feedback, PageHeading, TableBadge } from '../ui'

type Category = { id:string; name:string; position:number; selling:boolean }
type Dish = { id:string; category:string; name:string; unit:string; price:number; description:string|null; selling:boolean; soldOut:boolean }
type Area = { id:string; name:string; description:string|null }
type Table = { id:string; area:string; seats:number; x:number; y:number; enabled:boolean; state:TableState }
type Staff = { id:number|null; username:string; name:string; role:Role; phone:string|null; enabled:boolean }
type RevenueDay = { day:string; total:number; cash:number; transfer:number; count:number }
type Props = { revision:number; refresh:()=>void; notify:(notice:Notice)=>void }
type Editor = { type:'categories'|'dishes'|'areas'|'tables'|'staff'; value:Category|Dish|Area|Table|Staff|null }

export function Management({screen,revision,refresh,notify}:Props & {screen:'catalog'|'areas'|'staff'|'revenue'}) {
  const [selected,setSelected]=useState('')
  const [search,setSearch]=useState('')
  const [editor,setEditor]=useState<Editor|null>(null)
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  const categories=useResource<Category[]>(screen==='catalog'?'/management/categories':null,revision)?.data??[]
  const dishes=useResource<Dish[]>(screen==='catalog'?'/management/dishes':null,revision)?.data??[]
  const areas=useResource<Area[]>(screen==='areas'?'/management/areas':null,revision)?.data??[]
  const tables=useResource<Table[]>(screen==='areas'?'/management/tables':null,revision)?.data??[]
  const staff=useResource<Staff[]>(screen==='staff'?'/management/staff':null,revision)?.data??[]
  const category=categories.find(c=>c.id===selected)??categories[0]
  const area=areas.find(a=>a.id===selected)??areas[0]
  const areaTables=tables.filter(table=>table.area===area?.id)
  const columns=Math.min(100,Math.max(3,...areaTables.map(table=>table.x+2)))
  const rows=Math.min(100,Math.max(2,...areaTables.map(table=>table.y+2)))

  function edit(type: Editor['type'], value: Editor['value']) { setEditor({type,value});setError('') }
  async function save(event:FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if(!editor) return
    const fields=new FormData(event.currentTarget)
    const value=(name:string)=>String(fields.get(name)??'')
    const base={id:editor.value?.id??value('id').trim().toUpperCase(),name:value('name')}
    let input:object
    switch(editor.type) {
      case 'categories': input={...base,position:Number(value('position')),selling:fields.has('selling')};break
      case 'dishes': input={...base,category:value('category'),unit:value('unit'),price:Number(value('price')),description:value('description'),selling:fields.has('selling')};break
      case 'areas': input={...base,description:value('description')};break
      case 'tables': input={id:base.id,area:value('area'),seats:Number(value('seats')),x:Number(value('x')),y:Number(value('y')),enabled:fields.has('enabled')};break
      case 'staff': input={id:editor.value?.id??null,username:value('username'),name:base.name,role:value('role'),phone:value('phone'),enabled:fields.has('enabled'),password:value('password')};break
    }
    setBusy(true);setError('')
    try { await post(`/management/${editor.type}`,input);refresh();setEditor(null);notify({tone:'success',text:'Đã lưu thay đổi.'}) }
    catch(failure) { setError(errorMessage(failure)) }
    finally {setBusy(false)}
  }

  async function drop(id:string,x:number,y:number) {
    const table=areaTables.find(item=>item.id===id)
    if(!table||(table.x===x&&table.y===y))return
    try{await post('/management/tables',{...table,x,y});refresh();notify({tone:'success',text:`Đã đổi vị trí bàn ${id}.`})}
    catch(error){notify({tone:'error',text:errorMessage(error)});refresh()}
  }

  if(screen==='revenue') return <Revenue revision={revision}/>
  const currentName=screen==='catalog'?'Quản lý thực đơn':screen==='areas'?'Quản lý bàn và khu vực':'Quản lý nhân viên'
  const catalog=screen==='catalog', floor=screen==='areas'
  return <><PageHeading title={currentName} actions={<>
      {catalog&&<button className="button secondary" onClick={()=>edit('categories',null)}>Thêm danh mục</button>}
      {floor&&<button className="button secondary" onClick={()=>edit('areas',null)}>Thêm khu vực</button>}
      <button className="button primary" onClick={()=>edit(catalog?'dishes':floor?'tables':'staff',null)}><Plus size={17}/>{catalog?'Thêm món':floor?'Thêm bàn':'Thêm nhân viên'}</button>
    </>}/>
    <div className="ops-split"><section className="panel ops-panel">
      {catalog&&<><div className="panel-heading"><h2>Danh mục</h2>{category&&<button className="text-button" onClick={()=>edit('categories',category)}>Sửa danh mục</button>}</div>
        <div className="area-tabs">{categories.map(c=><button key={c.id} className={c.id===category?.id?'selected':''} onClick={()=>setSelected(c.id)}>{c.name}</button>)}</div>
        <div className="ops-scroll"><table className="ops-table"><thead><tr><th>Mã món</th><th>Tên món</th><th>Đơn vị</th><th>Đơn giá</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
          <tbody>{dishes.filter(d=>d.category===category?.id).map(d=><tr key={d.id}><td>{d.id}</td><td>{d.name}</td><td>{d.unit}</td><td>{money(d.price)}</td><td>{!d.selling?'Ngừng bán':d.soldOut?'Hết món':'Đang bán'}</td>
            <td><button className="text-button" onClick={()=>edit('dishes',d)}>Sửa</button></td></tr>)}</tbody></table></div></>}
      {floor&&<><div className="panel-heading"><h2>Khu vực</h2>{area&&<button className="text-button" onClick={()=>edit('areas',area)}>Sửa khu vực</button>}</div>
        <div className="area-tabs">{areas.map(a=><button key={a.id} className={a.id===area?.id?'selected':''} onClick={()=>setSelected(a.id)}>{a.name}</button>)}</div>
        <p className="help-text">Kéo bàn vào ô trống hoặc chọn bàn để chỉnh hàng và cột.</p><div className="ops-scroll"><div className="table-grid admin-floor" style={{gridTemplateColumns:`repeat(${columns}, minmax(96px,1fr))`}}>
          {Array.from({length:columns*rows},(_,index)=>{const x=index%columns,y=Math.floor(index/columns);const t=areaTables.find(item=>item.x===x&&item.y===y)
            return t?<button key={index} className="table-tile" draggable onDragStart={e=>e.dataTransfer.setData('text/plain',t.id)} onClick={()=>edit('tables',t)}><strong>{t.id}</strong>
              {t.enabled?<TableBadge state={t.state}/>:<span className="status status-dang_don">Ngừng sử dụng</span>}<small>{t.seats} chỗ · {x}, {y}</small></button>:
              <div key={index} className="floor-drop" onDragOver={e=>e.preventDefault()} onDrop={e=>{e.preventDefault();void drop(e.dataTransfer.getData('text/plain'),x,y)}}>{x}, {y}</div>})}
        </div></div></>}
      {!catalog&&!floor&&<><div className="panel-heading"><h2>Tài khoản nhân viên</h2><label className="search-field"><Search size={17}/><input aria-label="Tìm nhân viên" value={search} onChange={e=>setSearch(e.target.value)}/></label></div>
        <div className="ops-scroll"><table className="ops-table"><thead><tr><th>Họ tên</th><th>Tài khoản</th><th>Vai trò</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
        <tbody>{staff.filter(s=>searchText(`${s.name} ${s.username} ${s.phone??''}`).includes(searchText(search))).map(s=><tr key={s.id}><td>{s.name}</td><td>{s.username}</td>
          <td>{roles[s.role]}</td><td>{s.enabled?'Hoạt động':'Đã khóa'}</td><td><button className="text-button" onClick={()=>edit('staff',s)}>Sửa</button></td></tr>)}</tbody></table></div></>}
    </section><aside className="panel ops-panel">{editor?<form className="workflow-form" key={`${editor.type}:${editor.value?.id??'new'}`} onSubmit={save}>
      <div className="panel-heading"><h2>{editor.value?'Cập nhật':'Thêm mới'}</h2><button type="button" className="text-button" onClick={()=>setEditor(null)}>Đóng</button></div>
      {editor.type!=='staff'&&<label>Mã<input name="id" required maxLength={editor.type==='areas'?8:12} defaultValue={String(editor.value?.id??'')} readOnly={!!editor.value}/></label>}
      {editor.type!=='tables'&&<label>{editor.type==='staff'?'Họ tên':'Tên'}<input name="name" required maxLength={editor.type==='dishes'?150:100} defaultValue={(editor.value as Category|Dish|Area|Staff|null)?.name??''}/></label>}
      {editor.type==='categories'&&<><label>Thứ tự hiển thị<input name="position" type="number" min={0} required defaultValue={(editor.value as Category|null)?.position??0}/></label>
        <label className="check-field"><input type="checkbox" name="selling" defaultChecked={(editor.value as Category|null)?.selling??true}/> Đang bán</label></>}
      {editor.type==='dishes'&&<><label>Danh mục<select name="category" defaultValue={(editor.value as Dish|null)?.category??category?.id}>{categories.map(c=><option key={c.id} value={c.id}>{c.name}</option>)}</select></label>
        <div className="form-grid"><label>Đơn vị<input name="unit" required maxLength={30} defaultValue={(editor.value as Dish|null)?.unit??''}/></label>
        <label>Đơn giá VND<input name="price" type="number" min={1} max={999999999999} required defaultValue={(editor.value as Dish|null)?.price??''}/></label></div>
        <label className="check-field"><input type="checkbox" name="selling" defaultChecked={(editor.value as Dish|null)?.selling??true}/> Đang bán</label></>}
      {(editor.type==='dishes'||editor.type==='areas')&&<label>Mô tả<textarea name="description" maxLength={255} defaultValue={(editor.value as Dish|Area|null)?.description??''}/></label>}
      {editor.type==='tables'&&<><label>Khu vực<select name="area" defaultValue={(editor.value as Table|null)?.area??area?.id}>{areas.map(a=><option key={a.id} value={a.id}>{a.name}</option>)}</select></label>
        <label>Số chỗ<input name="seats" type="number" min={1} max={100} required defaultValue={(editor.value as Table|null)?.seats??4}/></label>
        <div className="form-grid"><label>Cột<input name="x" type="number" min={0} max={99} required defaultValue={(editor.value as Table|null)?.x??0}/></label>
        <label>Hàng<input name="y" type="number" min={0} max={99} required defaultValue={(editor.value as Table|null)?.y??0}/></label></div>
        <label className="check-field"><input type="checkbox" name="enabled" defaultChecked={(editor.value as Table|null)?.enabled??true}/> Đang sử dụng</label></>}
      {editor.type==='staff'&&<><label>Tên đăng nhập<input name="username" required defaultValue={(editor.value as Staff|null)?.username??''}/></label>
        <label>Điện thoại<input name="phone" type="tel" maxLength={20} defaultValue={(editor.value as Staff|null)?.phone??''}/></label>
        <label>Vai trò<select name="role" defaultValue={(editor.value as Staff|null)?.role??'PHUC_VU'}>{Object.entries(roles).map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></label>
        <label>Mật khẩu{editor.value?' mới (tùy chọn)':''}<input name="password" type="password" minLength={8} maxLength={72} required={!editor.value}/></label>
        <label className="check-field"><input type="checkbox" name="enabled" defaultChecked={(editor.value as Staff|null)?.enabled??true}/> Tài khoản hoạt động</label></>}
      {error&&<Feedback notice={{tone:'error',text:error}}/>}<button className="button primary" disabled={busy}>Lưu thay đổi</button>
    </form>:<Empty title={floor?'Chọn bàn để xem và chỉnh vị trí':catalog?'Chọn mục cần cập nhật':'Chọn nhân viên để chỉnh sửa'} icon={<Armchair size={22}/>}/>}</aside></div>
  </>
}

function Revenue({revision}:{revision:number}) {
  const today=restaurantDay()
  const [from,setFrom]=useState(`${today.slice(0,7)}-01`)
  const [to,setTo]=useState(today)
  const request=useResource<RevenueDay[]>(from&&to?`/management/revenue?from=${from}&to=${to}`:null,revision)
  const data=request?.data??[]
  const metrics=[['Doanh thu','total'],['Hóa đơn','count'],['Tiền mặt','cash'],['Chuyển khoản','transfer']] as const
  const maximum=Math.max(...data.map(d=>d.total),1)
  return <><PageHeading title="Thống kê doanh thu">Doanh thu theo ngày và hình thức thanh toán.</PageHeading><div className="ops-toolbar">
    <label>Từ ngày<input type="date" value={from} onChange={e=>setFrom(e.target.value)}/></label><label>Đến ngày<input type="date" value={to} onChange={e=>setTo(e.target.value)}/></label>
    <button className="button secondary" disabled={!data.length} onClick={()=>{const url=URL.createObjectURL(new Blob([`Ngày,Doanh thu,Tiền mặt,Chuyển khoản,Số hóa đơn\n${data.map(d=>[d.day,d.total,d.cash,d.transfer,d.count].join(',')).join('\n')}`],{type:'text/csv;charset=utf-8'}));const link=document.createElement('a');link.href=url;link.download='doanh-thu.csv';link.click();URL.revokeObjectURL(url)}}>Xuất CSV</button>
  </div>{request?.error&&<Feedback notice={{tone:'error',text:request.error}}/>}
    <div className="metric-grid">{metrics.map(([label,key])=>{const total=data.reduce((sum,d)=>sum+d[key],0);return <div className="metric" key={key}><span><small>{label}</small><strong>{key==='count'?total:money(total)}</strong></span></div>})}</div>
    <section className="panel ops-panel"><h2>Doanh thu theo ngày</h2>{!data.length&&<Empty title="Chưa có hóa đơn đã thu trong khoảng ngày"/>}
      <div className="ops-scroll"><table className="ops-table"><thead><tr><th>Ngày</th><th>Doanh thu</th><th>Tiền mặt</th><th>Chuyển khoản</th><th>Hóa đơn</th></tr></thead><tbody>
      {data.map(d=><tr key={d.day}><td>{d.day}</td><td>{money(d.total)}<progress aria-label={`Doanh thu ${d.day}`} max={maximum} value={d.total}/></td><td>{money(d.cash)}</td><td>{money(d.transfer)}</td><td>{d.count}</td></tr>)}</tbody></table></div></section></>
}
