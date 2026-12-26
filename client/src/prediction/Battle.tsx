import { useState } from 'react'
import { api } from '../api'
import type { Board, Props } from './usePredictions'

export function Battle({props,board,reload}:{props:Props;board:Board;reload:()=>void}) {
  const [busy,save]=useState(false)
  const [error,fail]=useState(false)
  const total=board.sides.reduce((n,s)=>n+s.fans,0)
  const [a,b]=board.sides
  const winner=a?.settled && b?.settled ? Math.sign(a.exact*b.settled-b.exact*a.settled) : null
  async function support(team:string) {
    if (!props.session) return props.signIn()
    save(true)
    fail(false)
    try { await api('/support',props.session.token,{gameId:props.game,team}) }
    catch { fail(true) }
    finally { save(false); reload() }
  }
  return <section className="feature" aria-label="Fan battle">
    <h2>Fan battle</h2>
    <p>{total ? total+' supporting' : 'No supporters yet'} · {board.supporting ? 'Locked · '+board.supporting :
      board.complete ? 'Game closed' : 'One team per game. Locks on selection.'}</p>
    <div className="choices">{props.teams.map(team=>{
      const side=board.sides.find(s=>s.team===team.id)
      return <button key={team.id} aria-pressed={team.id===board.supporting}
        disabled={!props.live||board.complete||busy||!!board.supporting||props.session?.user.role==='admin'}
        onClick={()=>support(team.id)}>{team.name}
        <small>{side?.fans??0} {(side?.fans??0)===1?"fan":"fans"} {total>0 && '· '+Math.round((side?.fans??0)*100/total)+'%'}</small>
      </button>
    })}</div>
    {board.sides.map(s=><p key={s.team}>{s.team} · {s.exact}/{s.settled} exact
      {s.settled>0 && ' ('+Math.round(s.exact*100/s.settled)+'%)'} · {s.points} pts</p>)}
    {board.complete && <b>{winner===null?'Both teams need settled picks':winner===0?'Accuracy tied':
      (winner>0?a?.team:b?.team)+' fans win on accuracy'}</b>}
    {error && <p role="alert">Could not select team. Check the current game and selection.</p>}
  </section>
}
