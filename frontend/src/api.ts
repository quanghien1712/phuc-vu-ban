import { useEffect, useState } from 'react'

type Problem = { code?: string; detail?: string }
type Token = { token: string; headerName: string }
let csrf: Promise<Token> | undefined

export class ApiError extends Error {
  constructor(public status: number, public code: string, detail: string) { super(detail) }
}

const base = '/api/v1'

export function clearToken() { csrf = undefined }

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(base + path, { cache: 'no-store', signal: AbortSignal.timeout(6000), ...init })
  if (!response.ok) {
    const problem = await response.json().catch((): Problem => ({})) as Problem
    if (response.status === 401 && path !== '/auth/login') window.dispatchEvent(new Event('session-expired'))
    throw new ApiError(response.status, problem.code ?? 'REQUEST_FAILED', problem.detail ?? 'Không thể xử lý yêu cầu lúc này.')
  }
  const payload = await response.text()
  return payload ? JSON.parse(payload) as T : undefined as T
}

export function get<T>(path: string, signal?: AbortSignal) {
  return request<T>(path, { signal: signal ? AbortSignal.any([signal, AbortSignal.timeout(6000)]) : AbortSignal.timeout(6000) })
}

export async function post<T>(path: string, body?: object): Promise<T> {
  const send = async () => {
    const token = await (csrf ??= request<Token>('/auth/csrf').catch(error => { clearToken(); throw error }))
    return request<T>(path, { method: 'POST', headers: { 'Content-Type': 'application/json', [token.headerName]: token.token },
      body: body === undefined ? undefined : JSON.stringify(body) })
  }
  try { return await send() }
  catch (error) {
    if (!(error instanceof ApiError) || error.status !== 403 || error.code !== 'ACCESS_DENIED') throw error
    clearToken()
    return send()
  }
}

export function errorMessage(error: unknown) {
  return error instanceof ApiError ? error.message : 'Chưa kết nối được máy chủ. Hãy kiểm tra mạng và thử lại.'
}

export function useResource<T>(path: string | null, revision: number) {
  const [state, setState] = useState<{ path: string; data?: T; error?: string }>()
  useEffect(() => {
    if (!path) return
    const controller = new AbortController()
    get<T>(path, controller.signal).then(data => setState({ path, data })).catch(error => {
      if (!controller.signal.aborted) setState(previous => ({ path, data: previous?.path === path ? previous.data : undefined,
        error: errorMessage(error) }))
    })
    return () => controller.abort()
  }, [path, revision])
  return state?.path === path ? state : undefined
}
