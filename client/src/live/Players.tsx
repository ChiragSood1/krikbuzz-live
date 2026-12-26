import { useState } from 'react'
import type { Snapshot } from './model'

export const rate = (value: number | null) => value === null ? '–' : value.toFixed(2)
const overs = (balls: number) => Math.floor(balls / 6) + '.' + balls % 6

export function Players({ snapshot: s, name }: { snapshot: Snapshot; name: (id: string) => string }) {
  const [full, expand] = useState(false)
  const [first, showFirst] = useState(false)
  const showOpening = full && first && s.innings === 2
  const innings = showOpening ? s.game.innings[0]! : s.game.innings.at(-1)!
  const stand = innings.partnerships.at(-1)!
  const complete = s.game.result || showOpening
  const active = [s.strikerId, s.nonStrikerId]
  const batters = innings.batting.filter(p => active.includes(p.playerId) || ((full || complete)
    && (p.ballsFaced || p.dismissedBy || [stand.batterA, stand.batterB].includes(p.playerId))))
  const bowlers = innings.bowling.filter(p => (!showOpening && p.playerId === s.bowlerId)
    || ((full || complete) && (p.legalBalls || p.runs)))
  const extras = innings.extras
  return <section className="players" id="card" aria-label="Player statistics">
    <div className="bar">
      <h2><svg viewBox="0 0 24 24" aria-hidden="true"><path d="m15 3 6 6L10 20l-6-6ZM7 17l-5 5"/><circle cx="19" cy="19" r="2.7"/></svg>
        {full || s.game.result ? 'Scorecard' : 'At the crease'}</h2>
      <button className="toggle" aria-expanded={full} onClick={() => { expand(!full); showFirst(false) }}>
        {full ? 'Back to live' : 'Full scorecard'} <span aria-hidden="true">{full ? '↑' : '→'}</span>
      </button>
    </div>
    {full && s.innings === 2 && <div className="innings">
      {s.game.innings.map((i, n) => <button key={i.battingTeam} aria-pressed={showOpening === (n === 0)}
        onClick={() => showFirst(n === 0)}>{i.battingTeam} {i.score.runs}/{i.score.wickets}</button>)}
    </div>}
    <table>
      <thead><tr><th>Batter</th><th>R</th><th>B</th><th>4s</th><th>6s</th><th>SR</th></tr></thead>
      <tbody>{batters.map(p => <tr key={p.playerId}>
        <th scope="row">{name(p.playerId)}
          {!complete && p.playerId === s.strikerId && <span className="strike" aria-label="On strike"> *</span>}
          {p.dismissedBy && <small>{p.dismissedBy.toLowerCase()}</small>}</th>
        <td><b>{p.runs}</b></td><td>{p.ballsFaced}</td><td>{p.fours}</td><td>{p.sixes}</td><td>{rate(p.strikeRate)}</td>
      </tr>)}</tbody>
    </table>
    <p className="stand">
      <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="8" cy="8" r="3"/><path d="M2 20v-2a6 5 0 0 1 12 0v2M15 5a3 3 0 0 1 0 6m2 3q5 0 5 6"/></svg>
      {complete ? 'Last partnership' : 'Partnership'} <strong>{stand.runs}</strong> ({stand.legalBalls} balls)
    </p>
    <table>
      <thead><tr><th>Bowler</th><th>O</th><th>M</th><th>R</th><th>W</th><th>Econ</th></tr></thead>
      <tbody>{bowlers.map(p => <tr key={p.playerId}>
        <th scope="row">{name(p.playerId)}</th><td>{overs(p.legalBalls)}</td><td>{p.maidens}</td><td>{p.runs}</td>
        <td><b>{p.wickets}</b></td><td>{rate(p.economy)}</td>
      </tr>)}</tbody>
    </table>
    {full && <p className="extras">Extras · {extras.wides} wides, {extras.noBalls} no-balls, {extras.byes} byes, {extras.legByes} leg-byes</p>}
  </section>
}
