import { useEffect, useState } from 'react'

const destinations = [
  ['live','Live Match','Live','Live','sports_cricket'],
  ['card','Scorecard','Box','Scorecard','table_rows'],
  ['predict','Predictions','Predict','Predict','bolt'],
  ['chat','Leaderboard','Chat','Chat','forum'],
] as const

function current() {
  const hash = location.hash.slice(1)
  return ['card','predict','chat','ranks','profile'].includes(hash) ? hash : 'live'
}

export function useDestination() {
  const [page, set] = useState(current)
  useEffect(() => {
    const update = () => set(current())
    window.addEventListener('hashchange', update)
    return () => window.removeEventListener('hashchange', update)
  }, [])
  return page
}

export function Navigation({ page, variant }: {page:string; variant:'top'|'switch'|'bottom'}) {
  const desktop = variant === 'top'
  const active = page === 'ranks' ? 'chat' : page === 'profile' ? 'predict' : page
  return <nav className={variant === 'bottom' ? 'dock' : 'segments '+variant}
    aria-label={desktop ? 'Primary navigation' : variant==='bottom' ? 'Mobile navigation' : 'Match sections'}>
    {destinations.map(([key,title,short,label,icon]) =>
      <a key={key} onClick={event=>{
        if (!desktop && !event.ctrlKey && !event.metaKey && location.hash==='#'+key) {
          event.preventDefault()
          window.scrollTo(0,0)
        }
      }} aria-current={key===active?'location':undefined}
        href={'#'+(desktop && key==='chat'?'ranks':key)}>
        {variant==='bottom' && <span className="symbol" aria-hidden="true">{icon}</span>}
        {desktop ? title : variant==='switch' ? short : label}
      </a>)}
  </nav>
}
