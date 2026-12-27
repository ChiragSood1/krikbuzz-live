import rcb from './RCB.svg'
import mi from './MI.svg'
import { Timeline } from './Timeline'
import { Reactions, useReactions } from './Reactions'
import { Away, Insights } from './Insights'
import { Digests, useDigests } from "../ai/Digests"
import { Ask } from "../ai/Ask"
import { useCommentary } from '../ai/useCommentary'
import { Navigation, type Page } from './Navigation'
import { Chat } from '../chat/Chat'
import { Feed, Recent } from './Deliveries'
import { Players, rate } from './Players'
import { useMatch } from './useMatch'

import type { Session } from '../auth/session'
import { PredictionPanel } from '../prediction/PredictionPanel'

export function Match({ session, signIn, feed, page }: {
  session: Session | null; signIn: () => void; feed: ReturnType<typeof useMatch>; page:Page
}) {
  const { view, events, status, stored, shell, retry } = feed
  const digests = useDigests(status==='Live')
  const commentary = useCommentary(events, status === 'Live')
  const counts = useReactions(events,view?.snapshot.game.gameId ?? 0,status==='Live')
  if (!view) return <section className="loading">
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
  const outcome = result && (result.by === 'TIE' ? 'Match tied' :
    winner.name + ' won by ' + result.margin + ' ' + unit + (result.margin === 1 ? '' : 's'))
  const progress = target ? Math.round(100*runs/target) : Math.round(100*s.score.legalBalls/(6*oversPerInnings))
  const live = status==='Live'
  const replay = first.id==='RCB' && second.id==='MI'
  const teamLabel = (team:typeof first) => replay
    ? <h2 aria-label={team.name}><span className="club-name">{team.name}</span><span className="club-code">{team.id}</span></h2>
    : <h2>{team.name}</h2>
  const crest = (team:typeof first) => replay
    ? <img className="crest club" src={team.id==='RCB'?rcb:mi} alt={team.id}/>
    : <b className="crest">{team.name.split(' ').map(w=>w[0]).join('')}</b>
  const highlights = new Set(digests.rows?.filter(d=>d.gameId===gameId && d.status==='Ready')
    .flatMap(d=>d.highlights.map(h=>h.ball.seq)))
  const gameBalls = balls.filter(b=>b.gameId===gameId)
  return <div className="hub" data-page={page} data-cursor={s.seq} data-game={gameId} data-innings={s.innings}>
    {(!live || stored===false) && <div className="bar warning">
      <span>{!live && view.savedAt && <>Last updated {new Date(view.savedAt).toLocaleString()} · Read only </>}
      {stored===false && 'Storage unavailable'}</span>
      {!live && <button onClick={retry}>Retry sync</button>}
    </div>}
    <div hidden={page!=='live'} className="live-head">
      <Away balls={balls} name={name} live={live} seq={s.seq}/>
      <section id="live" tabIndex={-1} className="match" aria-label="Live match" data-team={bat.id}>
        <div className="bar meta">
          {replay ? <>
            <span className="tag"><i className="dot"/>{result?'FINAL':live?'REPLAY':'SAVED REPLAY'} · {s.innings===1?'1ST':'2ND'} INN</span>
            <span className="mono fixture"><span className="wide">IPL 2025 · MATCH 21　 •　 WANKHEDE　 •　 </span>7 APR 2025{target && <>　 •　 TARGET <b>{target}</b></>}
              <span className="wide">　 •　 CRR <b>{rate(runRate)}</b>{target && <>　 •　 RRR <b className="accent">{rate(requiredRunRate)}</b></>}</span>
            </span>
          </> : <>
          <span className="tag"><i className="dot"/>{result?'FINAL':live?'LIVE':'SAVED'} · {s.innings===1?'1ST':'2ND'} INN<span className="wide">INGS · {oversPerInnings}-OVER SIM</span></span>
          <span className="mono">{target ? <>TARGET <b>{target}</b></> : <><span className="wide">GAME {gameId}</span><span className="narrow">{oversPerInnings}-OVER SIM</span></>}
            <span className="wide">　 •　 CRR <b>{rate(runRate)}</b>{target && <>　 •　 RRR <b className="accent">{rate(requiredRunRate)}</b></>}</span>
          </span>
          </>}
        </div>
        <div className="sides">
          <div className="bar batting">
            <div className="team">{crest(bat)}
              <div><small className="wide">{result?'Result':'Batting Now'}</small>{teamLabel(bat)}
                <small className="narrow">{result?'Final':'Batting'} · {overs} ov</small></div>
            </div>
            <div className="score"><strong key={runs+'-'+wickets} aria-live="polite">{runs}/{wickets}</strong>
              <div className="wide mono">{overs} overs</div></div>
          </div>
          <div className="equation">
            {outcome || <><b>{target?'Need '+runsNeeded:ballsRemaining+' balls'}</b>
            <span className="wide">{target?'from '+ballsRemaining+' balls':'remaining'}</span>
            <span className="narrow balls-left">{target && ' ('+ballsRemaining+'b)'}</span></>}
            {s.game.innings.at(-1)?.freeHit && <b className="gold"> Free hit</b>}
            <span className="narrow">CRR {rate(runRate)}{target && <> · RRR <b className="accent">{rate(requiredRunRate)}</b></>}</span>
          </div>
          <div className="bar field">
            <div className="opscore">{target ? <>{opening.runs}/{opening.wickets}
              <div className="mono wide">{opening.overs} overs</div><span className="narrow"> ({opening.overs})</span></> : 'Yet to bat'}</div>
            <div className="team opponent"><div><small className="wide">{target?'1st Innings':'Bowling'}</small>{teamLabel(field)}</div>
              {crest(field)}</div>
          </div>
        </div>
        <div className="bar activity">
          <div className="progress wide"><div className="bar mono"><span>{target?'CHASE':'INNINGS'} PROGRESS</span>
            <span>{target ? runs+' / '+target+' RUNS' : s.score.legalBalls+' / '+6*oversPerInnings+' BALLS'} ({progress}%)</span></div>
            <div className="track"><i style={{width:Math.min(100,progress)+'%'}}/></div></div>
          <Recent balls={recent} name={name}/>
        </div>
      </section>
    </div>
    {page!=='live' && <a className="ticker bar" href="#live" aria-label={'Return to live match, '+bat.name+' '+runs+' for '+wickets}>
      <span><i className="dot"/> {replay ? <>Replay · {bat.id}</> : bat.name} <b>{runs}/{wickets}</b> <span className="mono">({overs} ov)</span></span>
      <span>{outcome || (target ? 'Need '+runsNeeded+' from '+ballsRemaining : ballsRemaining+' balls left')} →</span>
    </a>}
    <Navigation variant="switch" page={page}/>
    <div hidden={page!=='live'} className="columns view">
      <div className="left">
        <Feed highlights={highlights} counts={counts} commentary={commentary} balls={gameBalls} name={name}/>
      </div>
      <div className="right">
        <Ask live={live} recent={recent.slice(-6)} context={outcome || (target
          ? bat.name+' need '+runsNeeded+' runs from '+ballsRemaining+' balls at a required rate of '+rate(requiredRunRate)+'.'
          : bat.name+' are '+runs+'/'+wickets+' after '+overs+' overs. '+ballsRemaining+' balls left.')}/>
        <div className="extras-panel">
          <Reactions key={'reactions-'+gameId} balls={recent} counts={counts} live={live} token={session?.token} signIn={signIn}/>
          <Timeline key={'timeline-'+gameId} balls={gameBalls} counts={counts} commentary={commentary} name={name}/>
          <Digests {...digests} name={name}/>
        </div>
      </div>
    </div>
    <div hidden={page!=='card'} className="columns view">
      <div className="left"><Players key={gameId} snapshot={s} name={name}/></div>
      <div className="right"><Insights snapshot={s} history={gameBalls} balls={recent} name={name}/></div>
    </div>
    <PredictionPanel page={page} teams={[first,second]} key={session?.user.id ?? 'guest'} session={session} signIn={signIn}
      target={s.nextPrediction} game={gameId} live={live} events={events}/>
    <Chat token={session?.token} signIn={signIn} live={live} events={events}/>
    <p className="storage mono" data-offline-ready={stored && shell}>Game {gameId} · #{s.seq} · {stored && shell ? 'Offline scorecard ready' : 'Offline copy unavailable'}</p>
  </div>
}
