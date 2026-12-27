import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { authenticate, type Mode, type Session } from './session'
import './account.css'

type Props = {
  session: Session | null; mode: Mode | null
  setSession: (session: Session | null) => void
  setMode: (mode: Mode | null) => void
}

export function Account({ session, setSession, mode, setMode }: Props) {
  const [expired, setExpired] = useState(false)
  const action = useRef<HTMLButtonElement>(null)
  const focusAfterChange = useRef(false)

  useEffect(() => {
    if (focusAfterChange.current) {
      action.current?.focus()
      focusAfterChange.current = false
    }
    if (!session) return
    const timer = window.setTimeout(() => {
      setSession(null)
      setExpired(true)
    }, session.expiresAt - Date.now())
    return () => window.clearTimeout(timer)
  }, [session])

  const [logoutError, setLogoutError] = useState(false)
  async function logout() {
    try {
      const result = await fetch('/api/auth/session', { method: 'POST', headers: { 'X-Krikbuzz': 'logout' } })
      if (!result.ok) throw new Error()
      setLogoutError(false)
      changeSession(null)
    } catch {
      setLogoutError(true)
    }
  }

  function changeSession(next: Session | null) {
    focusAfterChange.current = true
    setExpired(false)
    setMode(null)
    setSession(next)
  }

  return (
    <section className="account" aria-label="Fan account">
      {session ? (
        <>
          <div className="identity">
            <b aria-hidden="true">{session.user.name[0]?.toUpperCase()}</b>
            <span className="sr-only">{session.user.role === 'admin' ? 'Admin' : 'Fan'} · Signed in</span>
            <h2>{session.user.role==='fan' ? <a href="#profile">{session.user.name}</a> : session.user.name}</h2>
          </div>
          <button type="button" aria-label="Sign out" title="Sign out" ref={action} onClick={logout}><span className="symbol" aria-hidden="true">logout</span></button>
          {logoutError && <span className="expired" role="alert">Reconnect to sign out</span>}
        </>
      ) : (
        <>
          <p aria-live="polite" className={expired ? "expired" : "sr-only"}>
            {expired ? 'Session expired. Sign in again to continue.' : 'You’re viewing as a guest.'}
          </p>
          <div className="actions">
            <button className="login" type="button" ref={action} onClick={() => setMode('login')}>
              Sign in
            </button>
            <button type="button" className="primary" onClick={() => setMode('signup')} aria-label="Create account" title="Create account"><span className="symbol" aria-hidden="true">person_add</span></button>
          </div>
        </>
      )}
      {mode && <AuthDialog initialMode={mode} dismiss={() => setMode(null)} complete={changeSession} />}
    </section>
  )
}

type DialogProps = {
  initialMode: Mode
  dismiss: () => void
  complete: (session: Session) => void
}

function AuthDialog({ initialMode, dismiss, complete }: DialogProps) {
  const [mode, setMode] = useState(initialMode)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [visible, setVisible] = useState(false)
  const dialog = useRef<HTMLDialogElement>(null)
  const request = useRef<AbortController | null>(null)
  const signup = mode === 'signup'
  const label = signup ? 'Create account' : 'Sign in'

  useEffect(() => {
    const element = dialog.current!
    element.showModal()
    return () => {
      request.current?.abort()
      element.close()
    }
  }, [])

  useEffect(() => {
    dialog.current?.querySelector('input')?.focus()
  }, [mode])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (request.current) return
    setBusy(true)
    setError('')
    const controller = new AbortController()
    request.current = controller
    const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(10000)])
    const result = await authenticate(mode, new FormData(event.currentTarget), signal)
    if (controller.signal.aborted) return
    request.current = null
    setBusy(false)
    if ('error' in result) setError(result.error)
    else complete(result.session)
  }

  function switchMode() {
    setError('')
    setVisible(false)
    setMode(signup ? 'login' : 'signup')
  }

  return (
    <dialog ref={dialog} aria-labelledby="auth-heading" onClose={dismiss}>
      <div className="dialog-heading">
        <h2 id="auth-heading">{label}</h2>
        <button className="close" type="button" aria-label="Close" onClick={() => dialog.current?.close()}>×</button>
      </div>
      <form method="post" onSubmit={submit} aria-busy={busy}>
        {signup && (
          <label>Display name
            <input name="name" autoComplete="nickname" required maxLength={60} pattern=".*\S.*" />
          </label>
        )}
        <label>Email
          <input name="email" type="email" autoComplete="username" required maxLength={254} />
        </label>
        <div>
          <label htmlFor="password">Password</label>
          <div className="password">
            <input key={mode} type={visible ? 'text' : 'password'} id="password" name="password"
              required minLength={signup ? 8 : 1} maxLength={128}
              aria-describedby={signup ? 'password-help' : undefined}
              autoComplete={signup ? 'new-password' : 'current-password'} />
            <button type="button" aria-label={visible ? 'Hide password' : 'Show password'}
              onClick={() => setVisible(!visible)}>{visible ? 'Hide' : 'Show'}</button>
          </div>
          {signup && <small id="password-help">Use 8–128 characters.</small>}
        </div>
        {error && <p className="error" role="alert">{error}</p>}
        <button className="primary" disabled={busy}>
          {busy ? (signup ? 'Creating account…' : 'Signing in…') : label}
        </button>
      </form>
      <button type="button" className="switch" disabled={busy} onClick={switchMode}>
        {signup ? 'Already have an account? Sign in' : 'New here? Create account'}
      </button>
    </dialog>
  )
}
