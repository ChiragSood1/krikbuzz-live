import { useEffect, useState } from 'react'
import type { Ball } from '../live/model'
import { api } from '../api'

type Digest = { gameId: number; innings: number; status: string; highlights: {text:string; ball:Ball}[] }

export function useDigests(live:boolean) {
  const [rows, update] = useState<Digest[]>()
  const [error, fail] = useState(false)
  useEffect(() => {
    if (!live) return
    const controller = new AbortController()
    async function load() {
      try {
        const data = await api<Digest[]>('/summaries', undefined, undefined, controller.signal)
        if (!controller.signal.aborted) { update(data); fail(false) }
      } catch { if (!controller.signal.aborted) fail(true) }
    }
    void load()
    const timer = setInterval(load, 15000)
    return () => { clearInterval(timer); controller.abort() }
  }, [live])
  return {rows,error,live}
}

export function Digests({live,rows,error,name}:ReturnType<typeof useDigests> & {name:(id:string)=>string}) {
  return <section aria-label="Innings summaries" className="feature">
    <h2>Innings highlights</h2>
    {error ? <p>Summary unavailable · Retrying</p> : !rows?.length && <p>{live ? 'Available after an innings ends' : 'Reconnect for highlights'}</p>}
    {rows?.map(row => <div key={row.gameId+'-'+row.innings}>
      <p>Game {row.gameId} · Innings {row.innings} · {row.status === 'Ready' ? 'AI selection' : row.status}</p>
      {row.highlights.map(({text,ball:b}) => <details key={text}>
        <summary>{text}</summary>
        <p>#{b.seq} · Over {b.over}, attempt {b.attemptInOver} · {name(b.bowlerId)} to {name(b.strikerId)}
          {' · '}{b.outcome.kind} +{b.runs} · {b.score.runs}/{b.score.wickets}</p>
      </details>)}
    </div>)}
  </section>
}
