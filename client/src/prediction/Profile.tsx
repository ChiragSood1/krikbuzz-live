import { Alerts } from '../live/Alerts'
import { useEffect, useRef, useState } from 'react'
import { api } from '../api'
import type { Session } from '../auth/session'

type Badge = { code:string; progress:number; goal:number; unlockedAt:string|null }
const badges = [
  ['M15 9v14m0-14 6 3-6 3','Submit your first prediction'],
  ['M10 16h12m-6-6v12M11 11l10 10','Three exact picks in a row in one game'],
  ['M16 8l2 6 6 2-6 2-2 6-2-6-6-2 6-2z','Five exact picks in a row in one game'],
  ['M9 21l5-6 3 3 6-9m-6 0h6v6','Exact pick below 20% with at least five fans'],
  ['M9 12l4 3 3-6 3 6 4-3-2 9H11z','Finish first among five or more scoring fans'],
  ['M9 20l6-9v10m4-9v8m4-8v8','Earn 100 points across games'],
  ['M18 8l-8 10h6l-2 6 8-10h-6z','Beat the crowd three times'],
] as const

export function Profile({session,activity,live}:{session:Session; activity:string; live:boolean}) {
  const [items,set] = useState<Badge[]>([])
  const [notice,show] = useState('')
  const last = useRef<Badge[] | undefined>(undefined)
  useEffect(()=>{
    if (!live) return
    const request = new AbortController()
    api<Badge[]>('/achievements',session.token,{},request.signal).then(next=>{
      if (request.signal.aborted) return
      const prior = last.current
      const fresh = prior && next.find((item,i)=>item.unlockedAt && !prior[i]?.unlockedAt)
      show(fresh ? 'Unlocked · '+fresh.code : '')
      last.current=next
      set(next)
    }).catch(()=>{ if (!request.signal.aborted) show('Collection unavailable') })
    return ()=>request.abort()
  },[activity,live,session])
  return <section className="feature" id="profile">
    <h2>{session.user.name} · Fan profile</h2>
    <p aria-live="polite">{notice}</p>
    <details><summary>Achievements · {items.filter(b=>b.unlockedAt).length} of 7</summary>
      {!live && <p>Reconnect to update your collection.</p>}
      {items.map((item,i)=><div className="medal" key={item.code} data-earned={!!item.unlockedAt}>
        <svg viewBox="0 0 32 34" aria-hidden="true">
          <path d="M16 2 29 8v10Q29 25 16 32 3 25 3 18V8Z" fill="currentColor"/>
          <path d={badges[i]?.[0]} fill="none" stroke="white" strokeWidth="2" strokeLinejoin="round"/>
        </svg>
        <div><strong>{item.code}</strong> · {item.unlockedAt ?
          new Date(item.unlockedAt).toLocaleDateString() : item.progress+'/'+item.goal}
          <p>{badges[i]?.[1]}</p></div>
      </div>)}
    </details>
    <Alerts token={session.token}/>
  </section>
}
