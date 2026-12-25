import { useEffect, useRef, useState } from 'react'
import { api, ApiError } from '../api'

type Proof = { seq: number; innings: number; over: number; attempt: number; bowler: string; batter: string
  outcome: string; runs: number; batRuns: number; score: string }
type Answer = { answer: string; gameId: number; asOfSeq: number; evidence: Proof[] }

export function useQuestion() {
  const [response, setResponse] = useState<Answer>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const active = useRef<AbortController | null>(null)
  useEffect(() => () => active.current?.abort(), [])

  async function ask(question: string) {
    if (!question.trim() || active.current) return
    const controller = new AbortController()
    active.current = controller
    setBusy(true)
    setResponse(undefined)
    setError('')
    try {
      const reply = await api<Answer>('/ask', undefined, { question }, controller.signal)
      if (!controller.signal.aborted) setResponse(reply)
    } catch (failure) {
      if (!controller.signal.aborted) setError(failure instanceof ApiError && failure.status === 400
        ? 'Ask one question of up to 240 characters.' : 'Match assistant unavailable. Try again shortly.')
    } finally {
      active.current = null
      if (!controller.signal.aborted) setBusy(false)
    }
  }
  return { response, busy, error, ask }
}
