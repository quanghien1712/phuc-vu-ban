import { useCallback, useEffect, useRef, useState } from 'react'
import { ApiError, errorMessage, post } from './api'

export type CartLine = { dishId: string; quantity: number; note: string; replaces?: number }
type SendResult = { lines: { id: number }[]; warnings: { message: string }[] }
type Pending = { key: string; actor: number; path: string; body: object; kind: 'send' | 'cook' | 'adjust'; draftKey?: string }
export type Notice = { tone: 'success' | 'warning' | 'error'; text: string }

let database: Promise<IDBDatabase> | undefined
function openDatabase() {
  return database ??= new Promise<IDBDatabase>((resolve, reject) => {
    const request = indexedDB.open('sen-viet', 1)
    request.onupgradeneeded = () => {
      request.result.createObjectStore('drafts')
      request.result.createObjectStore('pending', { keyPath: 'key' }).createIndex('actor', 'actor')
    }
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  }).catch(error => { database = undefined; throw error })
}

async function transact<T>(stores: string | string[], mode: IDBTransactionMode, action: (tx: IDBTransaction) => IDBRequest<T>) {
  const db = await openDatabase()
  return new Promise<T>((resolve, reject) => {
    const tx = db.transaction(stores, mode)
    const request = action(tx)
    tx.oncomplete = () => resolve(request.result)
    tx.onabort = () => reject(tx.error ?? new Error('Không thể lưu trên thiết bị.'))
    tx.onerror = () => reject(tx.error ?? request.error)
  })
}

export const draftKey = (actor: number, order: number) => `${actor}:${order}`
export const readDraft = (key: string) => transact<CartLine[] | undefined>('drafts', 'readonly', tx => tx.objectStore('drafts').get(key))
export const saveDraft = (key: string, value: CartLine[]) => transact('drafts', 'readwrite', tx => tx.objectStore('drafts').put(value, key))
const commands = (actor: number) => transact<Pending[]>('pending', 'readonly', tx => tx.objectStore('pending').index('actor').getAll(actor))

export async function hasSavedDraft(actor: number) {
  const drafts = await transact<CartLine[][]>('drafts', 'readonly', tx =>
    tx.objectStore('drafts').getAll(IDBKeyRange.bound(`${actor}:`, `${actor}:\uffff`)))
  return drafts.some(draft => draft.length > 0)
}

// RFC 4122 version 4 using the random source that works on a LAN HTTP origin as well.
export function commandId() {
  const bytes = crypto.getRandomValues(new Uint8Array(16))
  bytes[6] = (bytes[6] & 0x0f) | 0x40
  bytes[8] = (bytes[8] & 0x3f) | 0x80
  const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('')
  return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-')
}

export function useOutbox(actor: number, notify: (notice: Notice) => void, refresh: () => void) {
  const [pending, setPending] = useState<Pending[]>([])
  const [draftRevisions, setDraftRevisions] = useState<Record<string, number>>({})
  const syncing = useRef(false)
  const stopped = useRef(false)
  const update = useCallback(async () => {
    const queue = await commands(actor)
    if (!stopped.current) setPending(queue)
    return queue
  }, [actor])

  const sync = useCallback(async () => {
    if (syncing.current || stopped.current) return
    syncing.current = true
    try {
      const queue = await update()
      if (!navigator.onLine) return
      for (const item of queue) {
        if (stopped.current) break
        let accepted = false
        try {
          const result = await post<SendResult & {requestId?:number}>(item.path, item.body)
          accepted = true
          if (item.kind === 'send') {
            const warnings = result.warnings.map(warning => warning.message).join(' ')
            notify({ tone: warnings ? 'warning' : 'success', text: [`Đã gửi ${result.lines.length} dòng món đến bếp.`, warnings].filter(Boolean).join(' ') })
          }
          if (item.kind === 'adjust') notify({tone:'success',text:result.requestId ? `Đã gửi yêu cầu YC-${result.requestId}.` : 'Đã cập nhật dòng món.'})
        } catch (error) {
          if (!(error instanceof ApiError) || error.status === 401 || error.status >= 500) break
          notify({ tone: 'error', text: errorMessage(error) })
        }
        await transact(['drafts', 'pending'], 'readwrite', tx => {
          if (accepted && item.draftKey) tx.objectStore('drafts').delete(item.draftKey)
          return tx.objectStore('pending').delete(item.key)
        })
        const draft = item.draftKey
        if (draft) setDraftRevisions(previous => ({ ...previous, [draft]: (previous[draft] ?? 0) + 1 }))
        await update()
        refresh()
      }
    } catch {
      // A failed local write leaves the command available for the next retry.
    } finally { syncing.current = false }
  }, [notify, refresh, update])

  useEffect(() => {
    stopped.current = false
    void sync()
    const timer = window.setInterval(() => void sync(), 1600)
    const reconnect = () => void sync()
    window.addEventListener('online', reconnect)
    return () => { stopped.current = true; window.clearInterval(timer); window.removeEventListener('online', reconnect) }
  }, [sync])

  async function enqueue(item: Omit<Pending, 'actor'>) {
    await transact('pending', 'readwrite', tx => tx.objectStore('pending').add({ ...item, actor }))
    await update()
    void sync()
  }

  return { pending, draftRevisions, enqueue }
}
