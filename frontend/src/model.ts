export type Role = 'LE_TAN' | 'PHUC_VU' | 'BEP' | 'THU_NGAN' | 'QUAN_LY'
export type Employee = { id: number; username: string; name: string; role: Role }
export type TableState = 'TRONG' | 'DA_DAT' | 'CO_KHACH' | 'CHO_THANH_TOAN' | 'DANG_DON' | 'DA_GOP'
export type LineState = 'CHO' | 'DANG_LAM' | 'XONG' | 'DA_PHUC_VU' | 'DA_HUY' | 'HET_MON' | 'MIEN_PHI'

export type FloorTable = {
  id: string; area: string; areaName: string; seats: number; state: TableState; mainTable: string | null
  orderId: number | null; guests: number | null; ready: number
  checkedIn: boolean; bookedGuests: number | null; arrival: string | null
}
export type Dish = {
  id: string; category: string; categoryName: string; name: string; unit: string; price: number; available: boolean
}
export type Line = {
  id: number; orderId: number; tableId: string; dishId: string; name: string; quantity: number; unitPrice: number
  note: string | null; state: LineState; addedAt: string; startedAt: string | null; completedAt: string | null
  deliveredAt: string | null; area: string | null; pendingCancellation: boolean
}
export type Order = { id: number; tableId: string; guests: number; openedAt: string; state: string; tableState: TableState; lines: Line[] }
export type BillLine = { lineId: number; name: string; quantity: number; unitPrice: number; amount: number }
export type Bill = {
  id: number; orderId: number; tableId: string; guests: number; state: 'TAM_TINH' | 'DA_THANH_TOAN' | 'DA_HUY'
  lines: BillLine[]; subtotal: number; serviceFee: number; discount: number; vat: number; total: number
  revision: string; cash: number | null; paidAt: string | null; cashier: string | null
  transfer: number | null; paymentMethod: string | null; replacementFor: number | null
  taxId: string | null; company: string | null; address: string | null; email: string | null
}
export type PaidBill = { bill: Bill; change: number }
export type BillSummary = { id: number; tableId: string; total: number; paidAt: string; state: Bill['state'] }
export type Request = { id: number; kind: string; orderId: number; tableId: string; lineId: number | null; dish: string | null
  invoiceId: number | null; amount: number | null; quantity: number | null; originalQuantity: number | null; reason: string
  state: string; decision: string | null; requester: string; decider: string | null; created: string }
export const requestKind: Record<string, string> = { HUY_MON: 'Hủy món', MIEN_PHI: 'Miễn phí món', GIAM_GIA: 'Duyệt giảm giá',
  HUY_HOA_DON: 'Hủy hóa đơn', BO_VE: 'Khách bỏ về', DONG_KHONG_THU_TIEN: 'Đóng không thu tiền' }
export const requestState: Record<string, string> = { CHO_DUYET: 'Chờ duyệt', DA_DUYET: 'Đã duyệt', TU_CHOI: 'Từ chối', DA_HUY: 'Đã hủy' }

export const tableState: Record<TableState, string> = {
  TRONG: 'Trống', DA_DAT: 'Đã đặt', CO_KHACH: 'Có khách', CHO_THANH_TOAN: 'Chờ thanh toán', DANG_DON: 'Đang dọn', DA_GOP: 'Đã gộp',
}
export const lineState: Record<LineState, string> = {
  CHO: 'Chờ làm', DANG_LAM: 'Đang làm', XONG: 'Chờ giao', DA_PHUC_VU: 'Đã phục vụ', DA_HUY: 'Đã hủy', HET_MON: 'Hết món', MIEN_PHI: 'Miễn phí',
}
export const roles: Record<Role, string> = { LE_TAN: 'Lễ tân', PHUC_VU: 'Phục vụ', BEP: 'Bếp', THU_NGAN: 'Thu ngân', QUAN_LY: 'Quản lý' }

const moneyFormat = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND', maximumFractionDigits: 0 })
const timeFormat = new Intl.DateTimeFormat('vi-VN', { hour: '2-digit', minute: '2-digit', timeZone: 'Asia/Ho_Chi_Minh' })
const dateFormat = new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium', timeZone: 'Asia/Ho_Chi_Minh' })
export const money = (amount: number) => moneyFormat.format(amount)
export const time = (value: string | Date) => timeFormat.format(new Date(value))
export const date = (value: string | Date) => dateFormat.format(new Date(value))
export const orderCode = (id: number) => `ORD-${String(id).padStart(4, '0')}`
export const billCode = (id: number) => `HĐ-${String(id).padStart(4, '0')}`
export const restaurantDay = (now = new Date()) => new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' }).format(now)
export const restaurantInputTime = (value = new Date()) => {
  const local = new Date(value.getTime() + 7 * 3600_000)
  return local.toISOString().slice(0,16)
}

export function searchText(value: string) {
  return value.toLowerCase().normalize('NFD').replace(/\p{Diacritic}/gu, '').replaceAll('đ', 'd')
}
