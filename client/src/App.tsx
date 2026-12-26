import { useEffect, useState } from 'react'
import { Match } from './live/Match'
import { readSession, type Mode, type Session } from './auth/session'
import { Account } from './auth/Account'

type Status = 'checking' | 'connected' | 'unavailable'

const labels: Record<Status, string> = {
  checking: 'Checking API…',
  connected: 'API connected',
  unavailable: 'API unavailable',
}

async function checkHealth(signal: AbortSignal): Promise<boolean> {
  const response = await fetch('/api/health', { signal, cache: 'no-store' })
  if (!response.ok || !response.headers.get('content-type')?.includes('application/json')) {
    return false
  }
  const data: unknown = await response.json()
  return typeof data === 'object' && data !== null && 'status' in data && data.status === 'ok'
}

export function App() {
  const [session, setSession] = useState<Session | null>(null)
  const [mode, setMode] = useState<Mode | null>(null)
  const [status, setStatus] = useState<Status>('checking')

  useEffect(() => {
    if (status !== 'checking') return
    const controller = new AbortController()
    const timeout = window.setTimeout(() => controller.abort(), 5000)
    let active = true

    checkHealth(controller.signal)
      .catch(() => false)
      .then(ok => {
        if (active) setStatus(ok ? 'connected' : 'unavailable')
      })

    return () => {
      active = false
      window.clearTimeout(timeout)
      controller.abort()
    }
  }, [status])

  useEffect(() => {
    const recheck = () => setStatus('checking')
    window.addEventListener('online', recheck)
    return () => window.removeEventListener('online', recheck)
  }, [])

  useEffect(() => {
    const abort = new AbortController()
    void fetch('/api/auth/session', {
      method: 'POST', headers: { 'X-Krikbuzz': 'restore' }, cache: 'no-store',
      signal: AbortSignal.any([abort.signal, AbortSignal.timeout(5000)]),
    }).then(async response => {
      if (!response.ok) return
      const restored = readSession(await response.json())
      if (!abort.signal.aborted && restored.expiresAt > Date.now()) setSession(current => current ?? restored)
    }).catch(() => { /* Guest access stays available offline. */ })
    return () => abort.abort()
  }, [])

  const health = (
      <footer className="wrap">
        <section aria-label="Connection check">
          <div role="status" data-state={status}>{labels[status]}</div>
          <button
            type="button"
            disabled={status === 'checking'}
            onClick={() => setStatus('checking')}
          >
            {status === 'unavailable' ? 'Retry' : 'Check again'}
          </button>
        </section>
      </footer>
  )
  return (
    <>
      <header><div className="wrap top">
        <h1>
          <svg viewBox="0 0 40 40" aria-hidden="true">
            <g transform="rotate(-45 20 20)">
              <circle cx="20" cy="20" r="18" fill="#eb253c"/>
              <path fill="none" stroke="white" strokeWidth="2" strokeDasharray="3 2" d="M2 17q18 9 36 0M2 22q18 9 36 0"/>
            </g>
          </svg>
          Krikbuzz&nbsp;<span>Live</span>
        </h1>
        <Account session={session} setSession={setSession} mode={mode} setMode={setMode} />
      </div></header>
      {status === "unavailable" && health}
      <main className="wrap"><Match session={session} signIn={() => setMode('login')} /></main>
      {status !== "unavailable" && health}

    </>
  )
}
