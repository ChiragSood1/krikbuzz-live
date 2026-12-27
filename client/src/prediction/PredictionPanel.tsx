import type { Page } from '../live/Navigation'
import { Battle } from './Battle'
import { Profile } from './Profile'
import { useState } from 'react'
import { api } from '../api'
import type { Ball } from '../live/model'
import { key, usePredictions } from './usePredictions'
import type { Props, Pick, Row } from './usePredictions'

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
      <summary><span className="rank-place">#{row.rank}</span> {row.name} {row.movement ? (row.movement > 0 ? '↑' : '↓') + Math.abs(row.movement) : ''}
        <b> {row.points} pts</b></summary>
      <p>{row.predictions} made · {row.settled} settled · {row.correct} correct · {row.accuracy ?? '–'}% accuracy · Streak {row.streak}</p>
    </details>
  </li>)}</ol>
}

export function PredictionPanel(props: Props & {page:Page}) {
  const { target, live, session, signIn } = props
  const { board, busy, error, reload, notice, submit } = usePredictions(props)
  const history = board?.history ?? []
  const selected = history.find(p => key(p) === key(target))
  const settled = history.filter(p => p.status === 'SETTLED')
  const ready = board && key(board.nextPrediction) === key(target)
  const votes = ready ? board.community.reduce((n, v) => n + v.count, 0) : 0
  const [choice,choose] = useState<{over:string;bucket:string}>()
  const bucket = selected?.bucket ?? (choice?.over===key(target) ? choice?.bucket : undefined)
  const blocked = busy || !live || !!selected || !!error || !ready || !target
  const profile = session?.user.role==='fan' && board ?
    <Profile session={session} live={live}
      activity={[props.game,key(history[0]??null),history[0]?.status,board.personal?.settled].join(':')}/> : null

  // Keep the badge listener mounted as predictions settle on other pages.
  const account = <div className="single view" hidden={props.page!=='profile'}>
    {profile || (session?.user.role!=='fan'
      ? <section className="feature"><h2>Fan profile</h2><button onClick={signIn}>Sign in to view your profile</button></section>
      : <p>{live ? error || 'Loading profile…' : 'Reconnect to load profile'}</p>)}
  </div>
  return <>
    {account}
    {props.page==='ranks' && <div className="single view">
    <section className="feature community" id="ranks" aria-label="Leaderboard">
      <h2>Leaderboard <span className="mono">Game {props.game}</span></h2>
      {board?.personal && <PersonalStats row={board.personal} />}
      {board ? <Leaderboard rows={board.rankings} /> : <p>{live ? error || 'Loading standings…' : 'Reconnect for standings'}</p>}
      {board && board.participants > 50 && <p>Top 50 of {board.participants} fans</p>}
      {session && <details><summary>My recent predictions</summary>
        {!history.length && <p>No picks yet.</p>}
        {history.map(p => p.status === 'SETTLED' ? <PredictionResult key={key(p)} pick={p} /> :
          <p key={key(p)}>Game {p.gameId} · I{p.innings} O{p.over} · {p.bucket} · {p.status === 'VOID' ? 'Void — over never started' : 'Pending'}</p>)}
      </details>}
    </section>
      {!board?.participants && <a className="accent" href="#predict">Make a prediction →</a>}
    </div>}
    {props.page==='predict' && <div className="columns view">
    <section className="feature picks left" id="predict" aria-label="Predictions">
      <div className="bar mono"><span>{target ? 'NEXT OVER · I'+target.innings+' O'+target.over : 'PREDICTIONS CLOSED'}</span>
        {board?.personal && <span className="accent">{board.personal.points} pts · {board.personal.accuracy ?? '–'}% · {board.personal.streak}W</span>}</div>
      <h2>How many runs will the next over produce?</h2>
      {!target && <p>Locked until the next game.</p>}
      {!live && <p>Predictions paused while reconnecting.</p>}
      {error && <p>{error} <button onClick={reload}>Retry rankings</button></p>}
      {target && !ready && !error && <p>Updating votes…</p>}
      {target && ready && <div className="choices" aria-label="Prediction options">
        {board.community.map(v => <button key={v.bucket} aria-pressed={v.bucket===bucket}
          disabled={blocked || session?.user.role==='admin'}
          onClick={()=>choose({over:key(target),bucket:v.bucket})}>{v.bucket}{votes>0 && ' ('+v.percentage+'%)'}</button>)}
      </div>}
      <div className="bar">
        <span className="mono">{votes ? votes+(votes===1?' fan voted':' fans voted') : 'No votes yet'}
          {settled[0] && <span className="good"> · Last +{settled[0].points} pts</span>}</span>
        {!session ? <button className="primary" disabled={!live} onClick={signIn}>Sign in to predict</button> :
          session.user.role==='fan' && <button className="primary" disabled={blocked || !bucket}
          onClick={()=>bucket && submit(bucket)}>{selected?'Submitted '+selected.bucket:busy?'Saving…':'Lock Prediction'}</button>}
      </div>
      <div aria-live="polite">{notice}</div>
      {settled[0]?.crowdWin && <div className="victory"><Crowd pick={settled[0]}/></div>}
      <details><summary>Scoring · 10 exact · 3 adjacent · 0 opposite</summary>
        {target && <p>Game {target.gameId} · Innings {target.innings} · Over {target.over} · Runs including extras</p>}
        <p>Beat the Crowd by picking exactly when the unique favourite misses. At least five votes required.</p>
      </details>
      {history.filter(p => p.status === 'PENDING' && key(p) !== key(target)).map(p =>
        <p key={key(p)}>Locked · I{p.innings} O{p.over} · {p.bucket} runs</p>)}
      {settled[0] && <PredictionResult key={key(settled[0])} pick={settled[0]} />}
    </section>
    <div className="right">
    {board?.sides && <Battle key={props.game} board={board} props={props} reload={reload}/>}
      <a className="bar standings-link" href="#ranks">Leaderboard <span>{board?.personal ? 'Your rank #'+board.personal.rank : 'View standings'} →</span></a>
    </div>
    </div>}
  </>
}
