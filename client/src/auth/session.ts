export type Mode = 'signup' | 'login'

export type Session = {
  token: string
  expiresAt: number
  user: { id: string; email: string; name: string; role: 'fan' | 'admin' }
}

type Result = { session: Session } | { error: string }

export function readSession(data: unknown): Session {
  if (!data || typeof data !== 'object' || !('token' in data) || !('user' in data)) {
    throw new Error('Missing session')
  }
  const { token, user } = data
  if (typeof token !== 'string' || !user || typeof user !== 'object'
    || !('name' in user) || typeof user.name !== 'string'
    || !('email' in user) || typeof user.email !== 'string'
    || !('id' in user) || typeof user.id !== 'string'
    || !('role' in user) || (user.role !== 'fan' && user.role !== 'admin')) {
    throw new Error('Invalid session')
  }

  // Only schedule UI expiry here. Spring independently verifies every protected request.
  const payload = token.split('.')[1]
  if (!payload) throw new Error('Missing token payload')
  const claims = JSON.parse(atob(payload.replaceAll('-', '+').replaceAll('_', '/')))
  if (!Number.isSafeInteger(claims?.exp)) throw new Error('Invalid expiry')
  const { id, name, email, role } = user
  return { token, expiresAt: claims.exp * 1000, user: { id, name, email, role } }
}

export async function authenticate(mode: Mode, fields: FormData, signal: AbortSignal): Promise<Result> {
  const credentials = { email: fields.get('email'), password: fields.get('password') }
  const body = mode === 'signup' ? { ...credentials, name: fields.get('name') } : credentials
  try {
    const response = await fetch('/api/auth/' + mode, {
      method: 'POST',
      headers: { 'X-Krikbuzz': 'remember', 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
      cache: 'no-store',
      signal,
    })
    switch (response.status) {
      case 400: return { error: 'Check your details and try again.' }
      case 429: return { error: 'Too many attempts. Retry in one minute.' }
      case 401: return { error: 'Email or password is incorrect.' }
      case 409: return { error: 'This email already has an account. Sign in instead.' }
    }
    if (!response.ok) return { error: 'Account service unavailable. Please try again.' }
    return { session: readSession(await response.json()) }
  } catch {
    return { error: 'Couldn’t connect to your account. Check your connection and try again.' }
  }
}
