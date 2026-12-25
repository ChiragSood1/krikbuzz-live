import { useEffect, useState } from 'react'
import { api } from '../api'

type Line = { matchId: string; seq: number; status: 'READY' | 'PENDING' | 'RUNNING' | 'FAILED'; line: string | null }
type History = { enabled: boolean; lines: Line[] }

export function useCommentary(events: EventTarget, live: boolean) {
  const [lines, setLines] = useState(new Map<number, Line>())
  const [enabled, setEnabled] = useState(false)
  useEffect(() => {
    if (!live) return
    const controller = new AbortController()
    const { signal } = controller
    function merge(batch: Line[]) {
      setLines(previous => {
        const next = new Map(previous)
        for (const item of batch) {
          if (item.matchId !== 'demo' || !Number.isSafeInteger(item.seq)) continue
          const current = next.get(item.seq)?.status
          if (current !== 'READY' && (current !== 'FAILED' || item.status === 'READY')) next.set(item.seq, item)
        }
        const latest = Math.max(0, ...next.keys())
        for (const key of next.keys()) if (key <= latest - 100) next.delete(key)
        return next
      })
    }
    function receive(e: Event) { merge([(e as CustomEvent<Line>).detail]) }
    async function load() {
      try {
        const result = await api<History>('/commentary', undefined, undefined, signal)
        if (!signal.aborted) { merge(result.lines); setEnabled(result.enabled) }
      } catch { if (!signal.aborted) setEnabled(false) }
    }
    events.addEventListener('commentary', receive)
    void load()
    const refresh = setInterval(load, 60000)
    return () => {
      clearInterval(refresh)
      controller.abort()
      events.removeEventListener('commentary', receive)
    }
  }, [events, live])
  return { lines, enabled: enabled && live }
}
