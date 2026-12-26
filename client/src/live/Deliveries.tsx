import { api } from '../api'
import { adapt, preferredVoice, voices } from './voices'
import { Totals, type Counts } from './Reactions'
import { useState, useEffect } from 'react'
import type { useCommentary } from '../ai/useCommentary'
import type { Ball } from './model'

const labels: Record<string, string> = {
  WIDE: 'Wide', NO_BALL: 'No-ball', BYE: 'Bye', LEG_BYE: 'Leg bye',
  CAUGHT: 'Caught', BOWLED: 'Bowled', LBW: 'LBW',
}
const abbreviations: Record<string, string> = { WIDE: 'Wd', NO_BALL: 'Nb', BYE: 'B', LEG_BYE: 'Lb' }
const plural = (runs: number) => runs + (runs === 1 ? ' run' : ' runs')

function summary(b: Ball) {
  const label = labels[b.outcome.kind]
  if (b.wicketType) return 'Wicket · ' + label
  if (label) return label + (b.runs > 1 ? ' · ' + plural(b.runs) : '')
  return b.runs === 6 ? 'Six!' : b.runs === 4 ? 'Four!' : b.runs ? plural(b.runs) : 'Dot ball'
}

function number(b: Ball) {
  return (b.over - 1) + '.' + b.ballInOver
}

function Chip({ ball }: { ball: Ball }) {
  const extra = abbreviations[ball.outcome.kind]
  const kind = ball.wicketType ? 'out' : extra ? 'extra' : ball.runs === 6 ? 'six' : ball.runs === 4 ? 'four' : ''
  return <span className={'chip ' + kind}>
    {ball.wicketType ? 'W' : extra ? (ball.runs > 1 ? ball.runs : '') + extra : ball.runs || '•'}
  </span>
}

type Props = { balls: Ball[]; name: (id: string) => string }

export function Recent({ balls, name }: Props) {
  const [selected, select] = useState<Ball>()
  useEffect(()=>{
    const match=/^#ball[/](\d+)[/](\d+)[/](\d+)[/](\d+)$/.exec(location.hash)
    if (!match) return
    const request=new AbortController()
    api<Ball[]>('/overs/'+match.slice(1,4).join('/'),undefined,undefined,request.signal)
      .then(rows=>select(rows.find(b=>b.seq===Number(match[4])))).catch(()=>undefined)
    return ()=>request.abort()
  },[])
  return <div className="recent">
    <span className="small">Last six</span>
    {balls.length === 0 && <small>Awaiting first ball</small>}
    {balls.slice(-6).map(ball =>
      <button key={ball.seq} aria-label={number(ball) + ' ' + summary(ball)} onClick={() => select(ball)}>
        <Chip ball={ball} />
      </button>)}
    {selected && <dialog className="delivery-detail" aria-label="Delivery details"
      ref={node => { if (node && !node.open) node.showModal() }} onClose={() => select(undefined)}>
      <div className="dialog-heading">
        <strong>Ball {number(selected)} · Attempt {selected.attemptInOver}</strong>
        <button className="close" aria-label="Close" onClick={e => e.currentTarget.closest('dialog')?.close()}>×</button>
      </div>
      <p>Game {selected.gameId} · Innings {selected.innings} · #{selected.seq}</p>
      <h2>{summary(selected)}</h2>
      <p>{name(selected.bowlerId)} to {name(selected.strikerId)}{selected.freeHit && ' · Free hit'}</p>
      <strong>{selected.battingTeam} {selected.score.runs}/{selected.score.wickets} after {selected.score.overs} overs</strong>
    </dialog>}
  </div>
}

export function Feed({ balls, name, commentary, counts }: Props & { counts: Counts; commentary: ReturnType<typeof useCommentary> }) {
  const [voice, switchVoice] = useState(preferredVoice)
  const [filter, set] = useState('All balls')
  const rows = balls.filter(b => filter === 'Wickets' ? b.wicketType :
    filter === 'Boundaries' ? b.batRuns >= 4 : true).reverse()
  return <section className="feed" aria-label="Ball-by-ball feed">
    <div className="bar">
      <h2><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M1 13h5l4-10 4 18 4-11 2 3h3"/></svg>Ball by ball</h2>
      <select aria-label="Filter deliveries" value={filter} onChange={e => set(e.target.value)}>
        <option>All balls</option><option>Boundaries</option><option>Wickets</option>
      </select>
    </div>
    {commentary.enabled && <div className="empty">Commentary <select aria-label="Commentary style" value={voice} onChange={e=>{
      switchVoice(e.target.value)
      try { localStorage.setItem('commentaryVoice',e.target.value) } catch { /* In-memory preference */ }
    }}>{voices.map(v=><option key={v}>{v}</option>)}</select>
      {voice!=='Professional' && <p>Style templates use recorded facts. Extra AI generation is off.</p>}
    </div>}
    {!commentary.enabled && <p className="empty">AI commentary paused · Showing recorded play</p>}
    {rows.length === 0 ? <p className="empty">{filter === 'All balls' ? 'Waiting for the first delivery.' :
      'No ' + filter.toLowerCase() + ' in this innings yet.'}</p> :
      <ol tabIndex={0} aria-label="Deliveries, newest first">{rows.map(b =>
        <li key={b.seq} data-seq={b.seq}>
          <span className="over">{number(b)}</span>
          <Chip ball={b} />
          <div>
            <strong>{summary(b)}{b.freeHit && ' · Free hit'}</strong>
            <p>{name(b.bowlerId)} to {name(b.strikerId)}</p>
            <Totals values={counts[b.seq]}/>
            {commentary.lines.get(b.seq)?.line
              ? <p data-ai="ready">{voice==='Professional'?'AI':voice+' template'} · {adapt(b,commentary.lines.get(b.seq)!.line!,voice)}</p>
              : commentary.enabled && <small>{commentary.lines.get(b.seq)?.status === 'FAILED'
                ? 'Commentary unavailable' : 'Commentary pending'}</small>}
          </div>
          <span className="total">{b.score.runs}/{b.score.wickets}</span>
        </li>)}</ol>}
  </section>
}
