import { useEffect, useState } from 'react'
import { restore, save } from './checkpoint'
import { historySize, Replay, valid } from './model'
import type { Ball, Snapshot, View } from './model'

type Status = 'Connecting' | 'Catching up' | 'Live' | 'Reconnecting' | 'Offline'
const endpoint = '/api/matches/demo'

async function request(path: string, signal: AbortSignal) {
  const response = await fetch(path, { cache: 'no-store', signal })
  if (!response.ok) throw Error('Match unavailable')
  return response.json()
}

async function initial(signal: AbortSignal): Promise<View> {
  const snapshot: Snapshot = await request(endpoint, signal)
  if (!valid(snapshot)) throw Error('Invalid match')
  const since = Math.max(0, snapshot.seq - historySize)
  const { balls }: { balls: Ball[] } = await request(endpoint + '/balls?since=' + since, signal)
  const recent = balls.filter(b => b.seq <= snapshot.seq)
  if (recent.length !== snapshot.seq - since || recent.some((b, i) =>
    b.type !== 'ball' || b.matchId !== snapshot.id || b.seq !== since + i + 1)) throw Error('Incomplete history')
  return { snapshot, balls: recent }
}

export function useMatch() {
  const [events] = useState(() => new EventTarget())
  const [view, render] = useState<View>()
  const [status, setStatus] = useState<Status>('Connecting')
  const [stored, setStored] = useState<boolean>()
  const [shell, setShell] = useState(false)
  useEffect(() => {
    if ('serviceWorker' in navigator) void navigator.serviceWorker.ready.then(() => setShell(true))
  }, [])
  const [attempt, refresh] = useState(0)
  useEffect(() => {
    let active = true
    let current: View | undefined
    let socket: WebSocket | undefined
    let abort: AbortController | undefined
    let timer: number | undefined
    let generation = 0
    let failures = 0

    function publish(state: View) {
      current = { ...state, schema: 1, savedAt: Date.now() }
      render(current)
      void save(current).then(ok => { if (active) setStored(ok) })
    }

    function cancel() {
      generation++
      window.clearTimeout(timer)
      abort?.abort()
      socket?.close()
      socket = undefined
    }

    function retry() {
      cancel()
      if (!active) return
      if (!navigator.onLine) {
        setStatus('Offline')
        return
      }
      setStatus('Reconnecting')
      const wait = Math.min(10000, 450 * 2 ** Math.min(failures++, 5))
      timer = window.setTimeout(connect, wait * (0.75 + Math.random() * 0.5))
    }

    function watchdog() {
      window.clearTimeout(timer)
      timer = window.setTimeout(retry, 10000)
    }

    async function connect() {
      cancel()
      if (!active) return
      const token = generation
      const fresh = () => active && token === generation
      if (!navigator.onLine) {
        setStatus('Offline')
        const saved = current ?? await restore()
        if (fresh() && saved) { current = saved; render(saved); setStored(true) }
        return
      }
      if (!current && failures === 0) {
        const saved = await restore()
        if (!fresh()) return
        if (saved) { current = saved; render(saved) }
      }
      if (!current) {
        abort = new AbortController()
        try {
          const state = await initial(AbortSignal.any([abort.signal, AbortSignal.timeout(6000)]))
          if (!fresh()) return
          publish(state)
        } catch {
          if (!fresh()) return
          const saved = await restore()
          if (!fresh()) return
          if (saved) { current = saved; render(saved) }
          else return retry()
        }
      }
      if (!current) return retry()
      const pending = new Replay(current)
      const url = new URL('/ws?matchId=demo&since=' + current.snapshot.seq, location.href)
      url.protocol = location.protocol === 'https:' ? 'wss:' : 'ws:'
      try {
        const ws = new WebSocket(url, 'krikbuzz.score.v1')
        socket = ws
        watchdog()
        ws.onopen = () => { if (fresh()) setStatus('Catching up') }
        ws.onclose = event => {
          if (!fresh()) return
          if (event.code === 1008) current = undefined
          retry()
        }
        ws.onmessage = event => {
          if (!fresh()) return
          try {
            const frame = JSON.parse(event.data)
            if (frame.type === 'ball') {
              pending.accept(frame)
              watchdog()
            } else if (frame.type === 'score') {
              if (current && frame.snapshot.seq < current.snapshot.seq) return
              publish(pending.seal(frame.snapshot))
              failures = 0
              setStatus('Live')
              watchdog()
            }
            else if (typeof frame.type === 'string') {
              events.dispatchEvent(new CustomEvent(frame.type, { detail: frame.data }))
            }
          } catch { retry() }
        }
      } catch { retry() }
    }

    function foreground() {
      if (document.visibilityState === 'visible') {
        setStatus('Reconnecting')
        void connect()
      }
    }

    void connect()
    window.addEventListener('online', connect)
    window.addEventListener('offline', retry)
    document.addEventListener('visibilitychange', foreground)
    return () => {
      active = false
      cancel()
      window.removeEventListener('online', connect)
      window.removeEventListener('offline', retry)
      document.removeEventListener('visibilitychange', foreground)
    }
  }, [attempt])

  return { view, events, status, stored, shell, retry: () => refresh(n => n + 1) }
}
