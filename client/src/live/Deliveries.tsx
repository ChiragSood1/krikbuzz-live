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
  const over = balls.at(-1)?.over ?? 1
  const current = balls.filter(b=>b.over===over)
  const legal = current.filter(b=>b.legal).length
  return <div className="recent">
    <span className="mono"><span className="wide">THIS OVER</span><span className="narrow">OVER {over}</span></span>
    <div className="balls">
    {current.map(ball =>
      <button key={ball.seq} aria-label={number(ball) + ' ' + summary(ball)} onClick={() => select(ball)}>
        <Chip ball={ball} />
      </button>)}
    {Array.from({length:6-legal},(_,i)=><span key={'slot'+i} className="chip slot">{legal+i+1}</span>)}
    </div>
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

export function Feed({ balls, name, commentary, counts, highlights }: Props & { highlights:Set<number>; counts: Counts; commentary: ReturnType<typeof useCommentary> }) {
  const [voice, switchVoice] = useState(preferredVoice)
  const [filter, set] = useState('All')
  const [expanded, expand] = useState(false)
  const current = balls.at(-1)?.innings
  useEffect(()=>expand(false),[current,balls.at(-1)?.gameId])
  const rows = balls.filter(b=>filter==='AI Key' ? highlights.has(b.seq) : b.innings===current && (filter==='Wickets' ? b.wicketType :
    filter==='Boundaries' ? b.batRuns>=4 : true)).reverse()
  const groups = new Map<string, Ball[]>()
  for (const b of balls) {
    const id = b.innings+'-'+b.over
    if (!groups.has(id)) groups.set(id,[])
    groups.get(id)!.push(b)
  }
  const history = [...groups.values()].reverse().filter(g=>g[0]!.innings!==current)
  function overSummary(group: Ball[]) {
    const end = group.at(-1)!
    return <><span>END OF OVER {end.over} ({end.battingTeam}): {end.score.runs}/{end.score.wickets}</span>
      <span>{group.map(b=>b.wicketType?'W':b.runs || '•').join(' · ')} ({plural(group.reduce((n,b)=>n+b.runs,0))})</span></>
  }
  const short = (id:string) => name(id).replace(/^(.)[^ ]+ /,'$1. ')
  function delivery(b:Ball, latest:boolean) {
    const line = commentary.lines.get(b.seq)
    return <li key={b.seq} data-seq={b.seq}>
      {filter==='All' && b.innings===current && (b.inningsComplete || b.legal && b.ballInOver===6) &&
        <div className="bar mono over-end">{overSummary(groups.get(b.innings+'-'+b.over)!)}</div>}
      <Chip ball={b}/>
      <div>
        <div className="bar"><strong>{filter==='AI Key' && 'I'+b.innings+' · '}{number(b)} · {short(b.bowlerId)} to {short(b.strikerId)}</strong>
          {latest && <span className="mono good wide">{b.battingTeam} {b.score.runs}/{b.score.wickets}</span>}</div>
        <p data-ai={line?.line?'ready':undefined}>{line?.line
          ? (voice==='Professional'?'AI':voice+' template')+' · '+adapt(b,line.line,voice)
          : <>{summary(b)}{b.freeHit && ' · Free hit'} · {b.battingTeam} {b.score.runs}/{b.score.wickets}
            <span className={latest?'':'wide'}> after {b.score.overs} overs.</span></>}</p>
        {latest && <div className="mono detail">{b.score.runRate.toFixed(2)} CRR · Attempt {b.attemptInOver} · #{b.seq}
          {commentary.enabled && !line?.line && (line?.status==='FAILED'?' · Commentary unavailable':' · Commentary pending')}</div>}
        <Totals values={counts[b.seq]}/>
      </div>
    </li>
  }
  const filters = ['All','Boundaries','Wickets','AI Key']
  return <section className={'feed'+(expanded?' expanded':'')} aria-label="Ball-by-ball feed">
    <div className="bar">
      <h2>Play-by-Play</h2>
      <div className="segments wide" aria-label="Commentary filters">
        {filters.map(f=><button key={f} aria-pressed={f===filter} onClick={()=>set(f)}>{f}</button>)}
      </div>
      <div className="mobile-filters">
        {(rows.length>3 || filter==='All' && history.length>0) &&
          <button aria-expanded={expanded} onClick={()=>expand(!expanded)}>{expanded?'Latest':'History'}</button>}
      <select className="narrow"  aria-label="Filter deliveries" value={filter} onChange={e=>set(e.target.value)}>
        {filters.map(f=><option key={f}>{f}</option>)}
      </select></div>
    </div>
    {!rows.length && <p>{filter==='All'?'Waiting for the first delivery.':filter==='AI Key'?'No AI-selected highlights for this game yet.':'No matching deliveries in this innings yet.'}</p>}
    <ol aria-label="Deliveries, newest first">{rows.map((b,i)=>delivery(b,i===0))}</ol>
    {filter==='All' && history.length>0 && <div className="history">
      {history.map(group=>{
        const end=group.at(-1)!
        return <details key={end.seq}>
          <summary className="mono">{overSummary(group)}</summary>
          <ol>{group.map(b=>delivery(b,false))}</ol>
        </details>
      })}
    </div>}
    {commentary.enabled ? <div className="style-picker">Commentary <select aria-label="Commentary style" value={voice} onChange={e=>{
      switchVoice(e.target.value)
      try { localStorage.setItem('commentaryVoice',e.target.value) } catch { /* In-memory preference */ }
    }}>{voices.map(v=><option key={v}>{v}</option>)}</select>
      {voice!=='Professional' && <p>Style templates use recorded facts. Extra AI generation is off.</p>}
    </div> : <small>Recorded play · AI commentary paused</small>}
  </section>
}
