import { useEffect, useState } from 'react'
import type { Session } from '../auth/session'
import type { Target } from '../live/model'
import { api, ApiError } from '../api'

export type Props = {
  teams: {id:string;name:string}[]
  game: number; target: Target | null; live: boolean; events: EventTarget
  session: Session | null; signIn: () => void
}
export type Pick = Target & {
  votes: number[]; crowdWin: boolean
  bucket: string; points: number | null; actualRuns: number | null; status: 'PENDING' | 'SETTLED' | 'VOID'
}
export type Row = {
  userId: string; name: string; rank: number; points: number; predictions: number; settled: number
  correct: number; accuracy: number | null; streak: number; bestStreak: number; movement: number | null
}
export type Board = {
  sides:{team:string;fans:number;settled:number;exact:number;points:number}[]
  supporting:string|null; complete:boolean
  gameId: number; version: number; nextPrediction: Target | null
  community: { bucket: string; count: number; percentage: number }[]
  rankings: Row[]; history: Pick[]; personal: Row | null; participants: number
}

export function key(t: Target | null) {
  return t ? [t.gameId, t.innings, t.over].join('-') : ''
}

export function usePredictions({ game, target, live, events, session }: Props) {
  const [board, setBoard] = useState<Board>()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [revision, refresh] = useState(0)
  const token = session?.token
  const coordinate = key(target)
  const reload = () => refresh(n => n + 1)

  useEffect(() => {
    if (!live) return
    const request = new AbortController()
    setError('')
    const update = (e: Event) => {
      const next = (e as CustomEvent<Board>).detail
      // Public broadcasts never contain personal history. A new target triggers a private reconciliation.
      setBoard(old => {
        if (!old || old.version >= next.version || next.gameId !== game) return old
        const personal = next.rankings.find(row => row.userId === session?.user.id) ?? old.personal
        return { ...next, supporting:old.supporting, personal, history: old.history }
      })
    }
    events.addEventListener('leaderboard', update)
    api<Board>('/leaderboard', token, undefined, request.signal).then(next => {
      if (request.signal.aborted) return
      setBoard(old => old && old.version > next.version
        ? { ...old, supporting:next.supporting, history: next.history, personal: old.rankings.find(r => r.userId === session?.user.id) ?? next.personal }
        : next)
    }).catch(() => { if (!request.signal.aborted) setError('Rankings unavailable.') })
    return () => { request.abort(); events.removeEventListener('leaderboard', update) }
  }, [game, coordinate, live, events, revision, session, token])

  // A completed over can leave the next eligible target unchanged until the following attempt.
  useEffect(() => {
    if (!live || !token) return
    const reconcile = (e: Event) => {
      const next = (e as CustomEvent<Board>).detail
      const me = next.rankings.find(r => r.userId === session?.user.id)
      if (!me || me.settled !== board?.personal?.settled || me.predictions !== board.personal.predictions) reload()
    }
    events.addEventListener('leaderboard', reconcile)
    return () => events.removeEventListener('leaderboard', reconcile)
  }, [events, live, token, session, board])

  useEffect(() => { setNotice('') }, [coordinate, live])
  async function submit(bucket: string) {
    if (!live || !target || !token || busy) return
    setBusy(true)
    setNotice('')
    try {
      await api('/predictions?gameId=' + target.gameId, token,
        { innings: target.innings, over: target.over, bucket })
      setNotice('Saved for innings ' + target.innings + ', over ' + target.over + '.')
    } catch (e) {
      setNotice(e instanceof ApiError && e.status === 409
        ? 'Already submitted or this over has closed.' : 'Could not confirm your pick. Check your history before trying again.')
    } finally {
      setBusy(false)
      reload()
    }
  }
  return { board: board?.gameId === game ? board : undefined, busy, error, reload, notice, submit }
}
