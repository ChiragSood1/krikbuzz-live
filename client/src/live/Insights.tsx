import { useEffect, useRef, useState } from 'react'
import { markVisible } from './checkpoint'
import { api } from '../api'
import type { Ball, Snapshot } from './model'
import './insights.css'

type Props = { balls: Ball[]; name: (id:string)=>string }
const runs = (balls:Ball[]) => balls.reduce((sum,b) => sum+b.runs,0)
const wickets = (balls:Ball[]) => balls.filter(b => b.wicketType)
const boundaries = (balls:Ball[]) => balls.filter(b => b.batRuns >= 4)

const count = (n:number, unit:string, plural = unit+'s') => n+' '+(n===1 ? unit : plural)

function group(balls:Ball[], key:(ball:Ball)=>string) {
  const groups = new Map<string,Ball[]>()
  for (const b of balls) {
    const id = key(b)
    if (!groups.has(id)) groups.set(id,[])
    groups.get(id)!.push(b)
  }
  return Array.from(groups.entries())
}

function Evidence({b,name}:{b:Ball;name:Props['name']}) {
  const [line, setLine] = useState('')
  return <details onToggle={e => {
    if (!e.currentTarget.open || !navigator.onLine || line) return
    api<{lines:{seq:number;line:string}[]}>('/commentary?since='+(b.seq-1))
      .then(data => setLine(data.lines.find(r => r.seq===b.seq)?.line || ''))
      .catch(() => undefined)
  }}>
    <summary>#{b.seq} · Over {b.over} · {b.wicketType || b.outcome.kind} +{b.runs}</summary>
    <p>Attempt {b.attemptInOver} · {name(b.bowlerId)} to {name(b.strikerId)} · {b.score.runs}/{b.score.wickets}</p>
    {line && <p>AI · {line}</p>}
  </details>
}

export function Away({balls,name,seq,live}:Props & {seq:number;live:boolean}) {
  const [opened, open] = useState(false)
  const [missed, show] = useState<Ball[]>([])
  const [error, fail] = useState(false)
  // A cold offline visit may have a saved score but no previous live socket.
  const visibleCursor = useRef<number | undefined>(undefined)
  const returning = useRef(true)
  const request = useRef(0)
  useEffect(() => {
    if (document.hidden) { returning.current = true; return }
    if (!live) {
      visibleCursor.current ??= seq
      returning.current = true
      return
    }
    const baseline = visibleCursor.current
    visibleCursor.current = seq
    const capture = returning.current
    returning.current = false
    const ticket = capture ? ++request.current : request.current
    void markVisible(seq).then(async stored => {
      const previous = stored ?? baseline
      if (!capture || previous === undefined || previous >= seq) return
      const source = balls[0] && balls[0].seq <= previous+1 ? balls :
        (await api<{balls:Ball[]}>('/balls?since='+previous)).balls
      const range = source.filter(b => b.seq>previous && b.seq<=seq)
      if (ticket !== request.current) return
      if (range.length!==seq-previous || range.some((b,i)=>b.seq!==previous+i+1)) throw Error()
      show(range)
      fail(false)
    }).catch(() => fail(true))
  }, [balls,seq,live])
  if (!missed.length) return error ? <p>Recap unavailable</p> : null
  return <section className="feature away" aria-label="While you were away">
    <div className="bar">
      <button className="recap" aria-expanded={opened} onClick={()=>open(!opened)}>
        <span className="accent"><span className="symbol wide" aria-hidden="true">history</span> While You Were Away</span>
        <span>{count(missed.length,'delivery','deliveries')} · {count(runs(missed),'run')} · {count(wickets(missed).length,'wicket')} · {count(boundaries(missed).length,'boundary','boundaries')}</span>
        <span className="wide">{opened?'Close Recap':'View Recap'}</span>
      </button>
      <button aria-label="Dismiss summary" onClick={()=>{show([]);open(false)}}><span className="symbol" aria-hidden="true">close</span></button>
    </div>
    {opened && <>
    {group(missed,b=>'Game '+b.gameId+' · Innings '+b.innings).map(([label,items])=>{
      const biggest = items.reduce((a,b) => (b.wicketType ? 10 : b.runs) > (a.wicketType ? 10 : a.runs) ? b : a)
      return <div key={label}><p>{label} · #{items[0]!.seq}–{items.at(-1)!.seq}</p>
        <b>{count(runs(items),'run')} · {count(wickets(items).length,'wicket')}</b>
        <p>{count(boundaries(items).length,'boundary','boundaries')} · {count(items.length,'delivery','deliveries')}</p>
        Key moment<Evidence b={biggest} name={name}/>
        <details><summary>All missed deliveries</summary>
          {items.map(b=><Evidence key={b.seq} b={b} name={name}/>)}</details>
      </div>
    })}
    <button onClick={()=>{ show([]); document.getElementById('live')?.focus() }}>Return to live</button></>}
  </section>
}

export function Insights({balls,name,snapshot,history}:Props & {snapshot:Snapshot; history:Ball[]}) {
  const [details, reveal] = useState(false)
  const stand = snapshot.game.innings.at(-1)!.partnerships.at(-1)!
  const start = balls.map(b=>!!b.wicketType && !b.inningsComplete).lastIndexOf(true)
  const pair = balls.slice(start+1)
  const contributions = [stand.batterA,stand.batterB].map(id=>({
    id, name:name(id).split(' ').at(-1), runs:pair.reduce((n,b)=>n+(b.strikerId===id?b.batRuns:0),0)
  }))
  const boundary = boundaries(balls).reduce((n,b)=>n+b.batRuns,0)
  const total = runs(balls)
  const share = total ? Math.round(100*boundary/total) : 0
  const trend = balls.map((b,i)=>({b,value:runs(balls.slice(Math.max(i-5,0),i+1))}))
  const max = Math.max(1,...trend.map(t=>t.value))
  const x = (i:number)=>6+148*i/Math.max(1,trend.length-1)
  const y = (n:number)=>54-40*n/max

  const overs = group(balls,b=>String(b.over))
  const currentHigh = Math.max(1,...overs.map(([,rows])=>runs(rows)))
  const chartBalls = snapshot.innings===2 ? history.filter(b=>b.innings===1) : balls
  const chartGroups = group(chartBalls,b=>String(b.over))
  const step = 160 / Math.max(5,chartGroups.length)
  const high = Math.max(1,...chartGroups.map(([,rows])=>runs(rows)))
  const last = balls.slice(-6)
  const prior = balls.slice(-12,-6)
  const change = runs(last)-runs(prior)
  return <section className="feature trends" aria-label="Match momentum">
    <div className="bar"><h2><button className="expand-chart" aria-label="Match Analytics, over details and wicket timeline" aria-expanded={details}
        onClick={()=>reveal(!details)}>Match Analytics {details?'−':'+'}</button></h2><span className="mono good">LAST {last.length}: {runs(last)}</span></div>
    <div>
      <div className="bar mono"><span className="good">Boundaries {share}%</span><span className="accent">Other runs {total?100-share:0}%</span></div>
      <div className="track split"><i style={{width:share+'%'}}/><i style={{width:(total?100-share:0)+'%'}}/></div>
    </div>
    <div className="charts">
      <div>RUNS / OVER ({snapshot.game.first.id})
        <svg viewBox="0 0 160 64" role="img" aria-label={'Runs by over '+chartGroups.map(([o,g])=>o+': '+runs(g)).join(', ')}>
          {chartGroups.map(([o,g],i)=>{
            const h=40*runs(g)/high
            return <g key={o}><title>Over {o} · {runs(g)} runs</title>
              <rect x={(i+.15)*step} y={50-h} width={step*.7} height={h} rx={Math.min(4,step/4)} fill={i===chartGroups.length-1?'var(--blue)':'var(--outline)'}/>
              {(chartGroups.length<=5 || i===0 || (i+1)%5===0) && <text x={(i+.5)*step} y="62" textAnchor="middle">{o}</text>}</g>
          })}
        </svg>
      </div>
      <div>MOMENTUM &amp; WICKET
        <svg viewBox="0 0 160 64" role="img" aria-label="Runs in the last six attempts at each delivery, wickets marked in red">
          <path d="M0 36h160" stroke="var(--outline)" strokeDasharray="3 3"/>
          <polyline stroke="var(--green)" strokeWidth="2.5" fill="none" points={trend.map((t,i)=>x(i)+','+y(t.value)).join(' ')}/>
          {trend.map(({b,value},i)=>b.wicketType || i===trend.length-1 ?
            <circle key={b.seq} cx={x(i)} cy={y(value)} r={b.wicketType?4:2.5} fill={b.wicketType?'var(--live)':'var(--green)'}>
              <title>{b.score.overs} · {value} runs {b.wicketType}</title></circle>:null)}
        </svg>
      </div>
    </div>
    <div className="stand">
      <div className="bar mono"><span>Partnership: <b>{stand.runs} ({stand.legalBalls}b)</b></span>
        <span>{contributions.map(c=>c.name+' '+c.runs).join(' · ')}</span></div>
      <div className="track">{contributions.map(c=><i key={c.id} style={{width:100*c.runs/Math.max(1,stand.runs)+'%'}}/>)}</div>
    </div>
    {details && <div className="breakdown">
    <p>Last {count(last.length,'attempt')} · <b>{count(runs(last),'run')}</b>
      {prior.length===6 && <> · {change>0?'+':''}{change} vs previous six</>}</p>
    <h3>Runs per over · current innings</h3>
    {overs.map(([over,rows])=><details key={rows[0]!.seq}>
      <summary>O{over} <span className="track"><i style={{width:100*runs(rows)/currentHigh+'%'}}/></span>
        {runs(rows)} / {wickets(rows).length}</summary>
      {rows.map(b=><Evidence b={b} name={name} key={b.seq}/>)}
    </details>)}
    <p>Runs / wickets · Includes extras and partial overs</p>
    <h3>Wicket timeline</h3>
    {!wickets(balls).length && <p>No wickets this innings</p>}
    {wickets(balls).map(b=><Evidence b={b} key={b.seq} name={name}/>)}
    </div>}
  </section>
}
