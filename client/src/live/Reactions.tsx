import { useState, useEffect } from 'react'
import { api, ApiError } from '../api'
import type { Ball } from './model'

const icons = ['🔥','👏','😭','🤯','🐐','❤️']
const labels = ['Incredible shot','Brilliant performance','Heartbreak','Unbelievable','Outstanding player','Support']
type Count = { seq:number; kind:number; total:number }
export type Counts = Record<number,number[]>

export function useReactions(events:EventTarget, game:number, live:boolean) {
  const [counts,set] = useState<Counts>({})
  useEffect(() => {
    set({})
    if (!live || !game) return
    const controller = new AbortController()
    function merge(rows:Count[]) {
      set(previous => {
        const next = {...previous}
        for (const row of rows) {
          const values = [...(next[row.seq] ?? [])]
          values[row.kind] = Math.max(values[row.kind] ?? 0, row.total)
          next[row.seq] = values
        }
        return next
      })
    }
    function receive(e:Event) {
      const data = (e as CustomEvent<{game:number;counts:Count[]}>).detail
      if (data.game === game) merge(data.counts)
    }
    events.addEventListener('reactions',receive)
    api<Count[]>('/reactions?game='+game,undefined,undefined,controller.signal)
      .then(rows => { if (!controller.signal.aborted) merge(rows) }).catch(() => undefined)
    return () => { controller.abort(); events.removeEventListener('reactions',receive) }
  },[game,events,live])
  return counts
}

export function Totals({ values }: { values?:number[] | undefined }) {
  return <span>{values?.map((n,i) => n ? <span key={i} aria-label={labels[i]+' '+n}> {icons[i]} {n}</span> : null)}</span>
}

export function Reactions({balls,counts,token,live,signIn}:{
  balls:Ball[]; counts:Counts; token:string|undefined; live:boolean; signIn:()=>void
}) {
  const [selected,choose] = useState<number>()
  const [motion,animate] = useState(true)
  const [note,show] = useState('')
  const [busy,save] = useState(false)
  const ball = balls.find(b=>b.seq===selected) ?? balls.at(-1)
  if (!ball) return null
  const seq = ball.seq
  async function react(kind:number) {
    if (!token) return signIn()
    save(true)
    try {
      await api('/reactions',token,{game:ball!.gameId,seq,kind})
      show('Reaction sent for #'+seq)
    } catch (e) {
      show(e instanceof ApiError && e.status===409 ? 'Already reacted or game closed' :
        e instanceof ApiError && e.status===429 ? 'Reaction limit reached. Try in a minute.' : 'Unable to react')
    } finally { save(false) }
  }
  return <section className="feature reactions" aria-label="Stadium reactions">
    <h2>Stadium reactions</h2>
    <p><select aria-label="React to delivery" value={selected ?? ''} onChange={e=>{choose(Number(e.target.value)||undefined);show('')}}>
      <option value="">Latest · #{balls.at(-1)?.seq}</option>
      {balls.slice().reverse().map(b=><option key={b.seq} value={b.seq}>#{b.seq} · {b.wicketType || b.runs+(b.runs===1?' run':' runs')}</option>)}
    </select> <label><input type="checkbox" checked={motion} onChange={e=>animate(e.target.checked)}/> Motion</label></p>
    <div className="emotes">{icons.map((icon,i)=><button key={icon} title={labels[i]} aria-label={labels[i]}
      disabled={!live||busy} onClick={()=>react(i)}>{icon}
      <small key={motion ? counts[seq]?.[i] : 0} className={motion ? 'pop' : ''}>{counts[seq]?.[i] ?? 0}</small></button>)}</div>
    <p aria-live="polite">{note || (!live ? 'Reactions paused' : token ? 'One reaction per ball' : 'Sign in to react')}</p>
  </section>
}
