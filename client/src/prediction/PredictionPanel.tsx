import { Battle } from './Battle'
import { Profile } from './Profile'
import { useState } from 'react'
import { api } from '../api'
import type { Ball } from '../live/model'
import { key, usePredictions } from './usePredictions'
import type { Props, Pick, Row } from './usePredictions'
import './features.css'

function Crowd({ pick }: { pick: Pick }) {
  const votes = pick.votes ?? []
  const total = votes.reduce((sum, count) => sum + count, 0)
  const highest = Math.max(...votes)
  const labels = ['0-5','6-10','11+']
  const favourite = votes.filter(n => n === highest).length === 1 ? labels[votes.indexOf(highest)] : null
  const correct = votes[pick.actualRuns! <= 5 ? 0 : pick.actualRuns! <= 10 ? 1 : 2] ?? 0
  return <div className="crowd">
    <b>{pick.crowdWin ? 'You beat the crowd' : 'Beat the crowd'}</b>
    <p>{total < 5 ? total+' of 5 fans needed for a crowd result' :
      !favourite ? 'Tied vote · No crowd winner' :
      'Crowd pick '+favourite+' · '+Math.round(correct*1000/total)/10+'% predicted correctly'}</p>
    {total > 0 && <small>{votes.map((count,i) => labels[i]+': '+count).join(' · ')} votes</small>}
  </div>
}

function PredictionResult({ pick }: { pick: Pick }) {
  const [balls, setBalls] = useState<Ball[]>()
  const [error, fail] = useState(false)
  return <details onToggle={e => {
    if (balls || !e.currentTarget.open) return
    fail(false)
    api<Ball[]>('/overs/' + key(pick).replaceAll('-', '/')).then(setBalls).catch(() => fail(true))
  }}>
    <summary>Game {pick.gameId} · I{pick.innings} O{pick.over} · {pick.bucket} → {pick.actualRuns} runs · +{pick.points}</summary>
    <Crowd pick={pick}/>
    <p>{pick.points === 10 ? 'Exact bucket' : pick.points === 3 ? 'Adjacent bucket' : 'Opposite bucket'} · {error
      ? 'Unable to load deliveries. Reopen to retry.' : balls?.map(b => b.wicketType ? 'W' :
        b.outcome.kind === 'BAT' ? b.runs : b.runs + ' ' + b.outcome.kind.toLowerCase()).join(' + ') ?? 'Loading…'}</p>
  </details>
}

function PersonalStats({ row }: { row: Row }) {
  return <p>Your rank <b>#{row.rank}</b> · {row.points} pts · {row.accuracy ?? '–'}% accuracy
    {' · '}Streak {row.streak} · Best {row.bestStreak}</p>
}

function Leaderboard({ rows }: { rows: Row[] }) {
  if (!rows.length) return <p>No predictions in this game yet.</p>
  return <ol aria-label="Live rankings">{rows.map(row => <li key={row.userId}>
    <details>
      <summary>#{row.rank} {row.name} {row.movement ? (row.movement > 0 ? '↑' : '↓') + Math.abs(row.movement) : ''}
        <b> {row.points} pts</b></summary>
      <p>{row.predictions} made · {row.settled} settled · {row.correct} correct · {row.accuracy ?? '–'}% accuracy · Streak {row.streak}</p>
    </details>
  </li>)}</ol>
}

export function PredictionPanel(props: Props) {
  const { target, live, session, signIn } = props
  const { board, busy, error, reload, notice, submit } = usePredictions(props)
  const history = board?.history ?? []
  const selected = history.find(p => key(p) === key(target))
  const settled = history.filter(p => p.status === 'SETTLED')
  const ready = board && key(board.nextPrediction) === key(target)
  const votes = ready ? board.community.reduce((n, v) => n + v.count, 0) : 0
  return <div className="features rail">
    <section className="feature" aria-label="Predictions">
      <h2><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="13" r="9"/><circle cx="11" cy="13" r="5"/><path d="M11 13 22 2m-4 0v4h4"/></svg>Predict the over</h2>
      {settled[0] && <p aria-live="polite">Last pick · Game {settled[0].gameId} · I{settled[0].innings} O{settled[0].over}
        {' · '}{settled[0].actualRuns} runs · <b>+{settled[0].points} pts</b></p>}
      {settled[0]?.crowdWin && <div key={key(settled[0])} className="victory" aria-live="polite">
        <Crowd pick={settled[0]}/>
      </div>}
      {target ? <p>Game {target.gameId} · Innings {target.innings} · Over {target.over} · Runs including extras</p>
        : <p>Locked until the next game.</p>}
      {!live && <p>Predictions paused while reconnecting.</p>}
      {error && <p>{error} <button onClick={reload}>Retry rankings</button></p>}
      {target && !ready && !error && <p>Updating votes…</p>}
      {target && ready && <>
        <div className="choices" aria-label="Prediction options">
          {board.community.map(v => <button key={v.bucket} aria-pressed={v.bucket === selected?.bucket}
            disabled={busy || !live || !!selected || session?.user.role !== 'fan' || !!error}
            onClick={() => submit(v.bucket)}>{v.bucket}{votes > 0 && <small>{v.percentage}%</small>}</button>)}
        </div>
        <p>{votes ? votes + (votes === 1 ? ' fan voted' : ' fans voted') : 'No votes yet'} · {selected
          ? 'Submitted ' + selected.bucket : '10 exact · 3 adjacent · 0 opposite'}</p>
      </>}
      {!session && <button disabled={!live} onClick={signIn}>Sign in to predict</button>}
      <div aria-live="polite">{busy ? 'Saving…' : notice}</div>
      {history.filter(p => p.status === 'PENDING' && key(p) !== key(target)).map(p =>
        <p key={key(p)}>Locked · I{p.innings} O{p.over} · {p.bucket} runs</p>)}
      {settled[0] && <PredictionResult key={key(settled[0])} pick={settled[0]} />}
    </section>
    <section className="feature" id="ranks" aria-label="Leaderboard">
      <h2>Leaderboard · Game {props.game}</h2>
      {board?.personal && <PersonalStats row={board.personal} />}
      {board ? <Leaderboard rows={board.rankings} /> : <p>{live ? error || 'Loading standings…' : 'Reconnect for standings'}</p>}
      {board && board.participants > 50 && <p>Top 50 of {board.participants} fans</p>}
      {session && <details><summary>My recent predictions</summary>
        {!history.length && <p>No picks yet.</p>}
        {history.map(p => p.status === 'SETTLED' ? <PredictionResult key={key(p)} pick={p} /> :
          <p key={key(p)}>Game {p.gameId} · I{p.innings} O{p.over} · {p.bucket} · {p.status === 'VOID' ? 'Void — over never started' : 'Pending'}</p>)}
      </details>}
    </section>
    {board?.sides && <Battle key={props.game} board={board} props={props} reload={reload}/>}
    {session?.user.role==='fan'  && board && <Profile session={session} live={live}
      activity={[props.game,key(history[0]??null),history[0]?.status,board.personal?.settled].join(':')}/>}
  </div>
}
