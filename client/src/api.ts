export const matchPath = '/api/matches/demo'

export class ApiError extends Error {
  constructor(readonly status: number) { super('Request failed') }
}

export async function api<T>(suffix: string, token?: string, body?: unknown, signal?: AbortSignal,
                              headers: Record<string, string> = {}): Promise<T> {
  const timeout = AbortSignal.timeout(12000)
  const response = await fetch(matchPath + suffix, {
    method: body === undefined ? 'GET' : 'POST',
    body: body === undefined ? undefined : JSON.stringify(body),
    headers: { ...headers, ...(token && { Authorization: 'Bearer ' + token }),
      ...(body !== undefined && { 'Content-Type': 'application/json' }) },
    cache: 'no-store', signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
  })
  if (!response.ok) throw new ApiError(response.status)
  return response.json()
}
