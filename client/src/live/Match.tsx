import { Away, Insights } from './Insights'
import { Digests } from "../ai/Digests"
import { Ask } from "../ai/Ask"
import { useCommentary } from '../ai/useCommentary'
import { Chat } from "../chat/Chat"
import { Crest } from './Crest'
import { Feed, Recent } from './Deliveries'
import { Players, rate } from './Players'
import { useMatch } from './useMatch'

import type { Session } from '../auth/session'
import { PredictionPanel } from '../prediction/PredictionPanel'

export function Match({ session, signIn }: { session: Session | null; signIn: () => void }) {
  const { view, events, status, stored, shell, retry } = useMatch()
  const commentary = useCommentary(events, status === 'Live')
  const light = <span aria-live="polite" data-connection={status}>{status}</span>
  if (!view) return <section className="loading">
    {light}
    <h2>{status === 'Connecting' ? 'Loading the match…' : status === 'Offline' ? 'No saved scorecard. Connect once to save a match.' : 'Waiting for the match feed'}</h2>
    {status !== 'Connecting' && <button onClick={retry}>Retry match</button>}
  </section>

  const { snapshot: s, balls } = view
  const { first, second, gameId, oversPerInnings, result } = s.game
  const { runs, wickets, overs, runRate, target, runsNeeded, ballsRemaining, requiredRunRate } = s.score
  const [bat, field] = s.innings === 1 ? [first, second] : [second, first]
  const opening = s.game.innings[0]!.score
  const players = [...first.players, ...second.players]
  const name = (id: string) => players.find(player => player.id === id)?.name ?? id
  const recent = balls.filter(b => b.gameId === gameId && b.innings === s.innings)
  const winner = result?.winner === first.id ? first : second
  const unit = result?.by === 'WICKETS' ? 'wicket' : 'run'
  const equation = result ? result.by === 'TIE' ? 'Match tied' :
    winner.name + ' won by ' + result.margin + ' ' + unit + (result.margin === 1 ? '' : 's') :
    target ? <>Need <b>{runsNeeded}</b> {runsNeeded === 1 ? 'run' : 'runs'} from <b>{ballsRemaining}</b> {ballsRemaining === 1 ? 'ball' : 'balls'}</> :
    <><b>{ballsRemaining}</b> {ballsRemaining === 1 ? 'ball' : 'balls'} remaining</>
  return <div data-cursor={s.seq} data-game={gameId} data-innings={s.innings}>
    <nav className="match-nav" aria-label="Match sections">
      <a href="#live">Live</a><a href="#card">Scorecard</a><a href="#chat">Chat</a>
      <a href="#ranks">Ranks</a><a href="#ask">Ask</a>
    </nav>
    <section id="live" tabIndex={-1} className="match" aria-label="Live match">
      <div className="stadium">
        <div className="meta small">
          {light}
          <span>Game {gameId}</span><span>{oversPerInnings} overs</span><span>Simulated</span>
        </div>
        <div className="sides">
          <div className="team">
            <Crest team={bat.id} />
            <h2>{bat.name}</h2>
            <span className="batting">{result ? 'Innings over' : 'Batting'}</span>
          </div>
          <div className="score">
            <div className="small">{result ? 'Result' : s.innings === 1 ? '1st innings' : '2nd innings'}</div>
            <strong key={runs+"-"+wickets} aria-live="polite" aria-atomic="true">{runs}<span>/</span>{wickets}</strong>
            <div className="metrics"><span><b>{overs}</b> Ov</span><span>CRR <b>{rate(runRate)}</b></span></div>
          </div>
          <div className="team">
            <Crest team={field.id} />
            <h2>{field.name}</h2>
            <span>{target ? opening.runs + '/' + opening.wickets + ' (' + opening.overs + ')' : 'Yet to bat'}</span>
          </div>
        </div>
        <div className="equation">
          <span>{equation}</span>
          {target !== null && !result && <span>Target <b>{target}</b> · RRR <b>{rate(requiredRunRate)}</b></span>}
          {s.game.innings.at(-1)?.freeHit && <em>Free hit</em>}
        </div>
      </div>
      <Recent balls={recent} name={name} />
    </section>
    <p className="empty" data-offline-ready={stored && shell}>
      {status !== 'Live' && view.savedAt && <>Last updated {new Date(view.savedAt).toLocaleString()} · Read only · </>}
      {stored === false ? 'Storage unavailable' : stored && shell ? 'Offline scorecard ready' : 'Offline copy unavailable'}
      {' · #'}{s.seq}
    </p>
    <Away balls={balls} name={name} live={status === 'Live'} seq={s.seq}/>
    <div className="centre">
    <PredictionPanel key={session?.user.id ?? 'guest'} session={session} signIn={signIn}
      target={s.nextPrediction} game={gameId} live={status === 'Live'} events={events} />
    <div className="columns">
      <Players key={gameId} snapshot={s} name={name} />
      <Feed commentary={commentary} balls={recent} name={name} />
    </div>
    <div className="features">
      <Chat key={session?.user.id ?? "guest"} token={session?.token} signIn={signIn} live={status === "Live"} events={events} />
      <Ask live={status === "Live"} />
      <Insights balls={recent} name={name}/>
      <Digests live={status === "Live"} name={name} />
    </div>
    </div>
  </div>
}
