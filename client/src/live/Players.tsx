import { useState } from 'react'
import type { Snapshot } from './model'

export const rate = (value: number | null) => value === null ? '–' : value.toFixed(2)
const overs = (balls: number) => Math.floor(balls / 6) + '.' + balls % 6

export function Players({ snapshot: s, name }: { snapshot: Snapshot; name: (id: string) => string }) {
  const [full, expand] = useState(true)
  const [first, showFirst] = useState(false)
  const showOpening = full && first && s.innings === 2
  const innings = showOpening ? s.game.innings[0]! : s.game.innings.at(-1)!
  const stand = innings.partnerships.at(-1)!
  const complete = s.game.result || showOpening
  const active = [s.strikerId, s.nonStrikerId]
  const batters = innings.batting.filter(p => active.includes(p.playerId) || ((full || complete)
    && (p.ballsFaced || p.dismissedBy || [stand.batterA, stand.batterB].includes(p.playerId))))
  if (!full && !complete) batters.sort((a,b)=>active.indexOf(a.playerId)-active.indexOf(b.playerId))
  const bowlers = innings.bowling.filter(p => (!showOpening && p.playerId === s.bowlerId)
    || ((full || complete) && (p.legalBalls || p.runs)))
  const extras = innings.extras
  return <section className="players" id="card" aria-label="Player statistics">
    <div className="bar">
      <h2>{full || s.game.result ? 'Scorecard' : 'Crease & Bowling'}</h2>
      <button className="toggle" aria-expanded={full} onClick={() => { expand(!full); showFirst(false) }}>
        {full ? 'Current players' : 'Full scorecard'} <span aria-hidden="true">{full ? '↑' : '→'}</span>
      </button>
    </div>
    {full && s.innings === 2 && <div className="innings">
      {s.game.innings.map((i, n) => <button key={i.battingTeam} aria-pressed={showOpening === (n === 0)}
        onClick={() => showFirst(n === 0)}>{i.battingTeam} {i.score.runs}/{i.score.wickets}</button>)}
    </div>}
    <table>
      <thead><tr><th>Batter</th><th>R</th><th>B</th><th>4s/6s</th><th>SR</th></tr></thead>
      <tbody>{batters.map(p => <tr key={p.playerId}>
        <th scope="row">{name(p.playerId)}
          {!complete && p.playerId === s.strikerId && <span className="strike" aria-label="On strike"> *</span>}
          {p.dismissedBy && <small>{p.dismissedBy.toLowerCase()}</small>}</th>
        <td><b>{p.runs}</b></td><td>{p.ballsFaced}</td><td>{p.fours} / {p.sixes}</td><td>{rate(p.strikeRate)}</td>
      </tr>)}</tbody>
    </table>
    {(full || complete) && <p className="partnership">
      {complete ? 'Last partnership' : 'Partnership'} <strong>{stand.runs}</strong> ({stand.legalBalls} balls)
    </p>}
    <table className={full || complete ? "" : "bowler"}>
      <thead><tr><th>Bowler</th><th>O</th><th>M</th><th>R</th><th>W</th><th>Econ</th></tr></thead>
      <tbody>{bowlers.map(p => <tr key={p.playerId}>
        <th scope="row">{name(p.playerId)}</th><td>{overs(p.legalBalls)}</td><td>{p.maidens}</td><td>{p.runs}</td>
        <td><b>{p.wickets}</b></td><td>{rate(p.economy)}</td>
      </tr>)}</tbody>
    </table>
    {full && <p className="extras">Extras · {extras.wides} wides, {extras.noBalls} no-balls, {extras.byes} byes, {extras.legByes} leg-byes</p>}
  </section>
}
