import { useEffect, useRef, useState } from 'react'
import { markVisible } from './checkpoint'
import { api } from '../api'
import type { Ball } from './model'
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
  const [missed, show] = useState<Ball[]>([])
  const [error, fail] = useState(false)
  const returning = useRef(true)
  const request = useRef(0)
  useEffect(() => {
    if (!live || document.hidden) { returning.current = true; return }
    const capture = returning.current
    returning.current = false
    const ticket = capture ? ++request.current : request.current
    void markVisible(seq).then(async previous => {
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
    <h2>While you were away</h2>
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
    <button onClick={()=>{ show([]); document.getElementById('live')?.focus() }}>Return to live</button>
  </section>
}

export function Insights({balls,name}:Props) {
  const overs = group(balls,b=>String(b.over))
  const high = Math.max(1,...overs.map(([,rows])=>runs(rows)))
  const last = balls.slice(-6)
  const prior = balls.slice(-12,-6)
  const change = runs(last)-runs(prior)
  return <section className="feature trends" aria-label="Match momentum">
    <h2>Match momentum</h2>
    <p>Last {count(last.length,'attempt')} · <b>{count(runs(last),'run')}</b>
      {prior.length===6 && <> · {change>0?'+':''}{change} vs previous six</>}</p>
    <h3>Runs per over</h3>
    {overs.map(([over,rows])=><details key={rows[0]!.seq}>
      <summary>O{over} <span className="track"><i style={{width:100*runs(rows)/high+'%'}}/></span>
        {runs(rows)} / {wickets(rows).length}</summary>
      {rows.map(b=><Evidence b={b} name={name} key={b.seq}/>)}
    </details>)}
    <p>Runs / wickets · Includes extras and partial overs</p>
    <h3>Wicket timeline</h3>
    {!wickets(balls).length && <p>No wickets this innings</p>}
    {wickets(balls).map(b=><Evidence b={b} key={b.seq} name={name}/>)}
  </section>
}
