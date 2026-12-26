import { useState } from 'react'
import type { Ball } from './model'
import type { useCommentary } from '../ai/useCommentary'
import { Totals, type Counts } from './Reactions'

export function moments(balls: Ball[]) {
  const events = new Map<number,{ball:Ball; labels:string[]}>()
  const mark = (ball:Ball,text:string) => {
    const event = events.get(ball.seq) ?? {ball,labels:[]}
    event.labels.push(text)
    events.set(ball.seq,event)
  }
  for (const innings of [1,2]) {
    const rows = balls.filter(b=>b.innings===innings)
    if (!rows.length) continue
    const totals = new Map<string,number>()
    let boundary=false, consecutive=false, stand=0, over=0, best=-1, expensive:Ball|undefined
    for (const b of rows) {
      if (b.batRuns>=4) {
        if (!boundary) mark(b,'First boundary')
        if (consecutive) mark(b,'Back-to-back boundaries')
        boundary=true
      }
      consecutive=b.batRuns>=4
      const before=totals.get(b.strikerId) ?? 0
      totals.set(b.strikerId,before+b.batRuns)
      for (const goal of [25,50,75,100,150]) {
        if (before<goal && before+b.batRuns>=goal) mark(b,'Batter reaches '+goal)
        if (stand<goal && stand+b.runs>=goal) mark(b,goal+' partnership')
      }
      stand+=b.runs
      if (b.wicketType) {
        mark(b,b.score.wickets===1 ? 'First wicket' : 'Wicket '+b.score.wickets)
        stand=0
      }
      over+=b.runs
      if (b.legal && b.ballInOver===6) {
        if (over>best) { best=over; expensive=b }
        over=0
      }
      if (b.inningsComplete) mark(b,'Innings complete')
      if (b.result) mark(b,b.result.by==='TIE' ? 'Tie' :
        b.score.runsNeeded===0 ? 'Target reached · Winning ball' : 'Winning ball')
    }
    if (expensive) mark(expensive,'Most expensive completed over · '+best)
  }
  return Array.from(events.values()).sort((a,b)=>b.ball.seq-a.ball.seq)
}

export function Timeline({balls,counts,commentary,name}:{
  balls:Ball[]; counts:Counts; commentary:ReturnType<typeof useCommentary>; name:(id:string)=>string
}) {
  const [selected,choose] = useState<Ball>()
  const events=moments(balls)
  const b=selected
  const over=balls.filter(row=>row.innings===b?.innings && row.over===b.over && row.seq<=b.seq)
  return <section className="feature timeline">
    <h2>Match timeline</h2>
    {!events.length && <p>Waiting for the first milestone.</p>}
    {b && <div className="crowd">
      <b>Historical · Game {b.gameId} · I{b.innings} · #{b.seq}</b>
      <p>{b.battingTeam} {b.score.runs}/{b.score.wickets} after {b.score.overs} overs · {name(b.bowlerId)} to {name(b.strikerId)}</p>
      <p>Over {b.over} through this ball · {over.map(row=>row.wicketType?'W':row.runs+(row.legal?'':' extra')).join(' · ')}</p>
      <p>{b.result ? 'Game complete' : b.inningsComplete ? 'Innings complete' :
        (b.score.target ? b.score.runsNeeded+' needed · ' : '')+b.score.ballsRemaining+' balls left'}</p>
      <p>{commentary.lines.get(b.seq)?.line ?? b.outcome.kind+' · '+b.runs+(b.runs===1?' run':' runs')} <Totals values={counts[b.seq]}/></p>
      <button onClick={()=>{choose(undefined);document.getElementById('live')?.focus()}}>Return to live</button>
    </div>}
    <ol>{events.map(({ball,labels})=><li key={ball.seq}><button aria-pressed={b?.seq===ball.seq} onClick={()=>choose(ball)}>
      <b>I{ball.innings} · {ball.over-1}.{ball.ballInOver}</b> {labels.join(' · ')}
    </button></li>)}</ol>
  </section>
}
