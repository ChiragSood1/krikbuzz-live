import { useEffect, useState } from 'react'

const destinations = [
  ['live','Live Match','Live','Live','sports_cricket'],
  ['card','Scorecard','Box','Scorecard','table_rows'],
  ['predict','Predictions','Predict','Predict','bolt'],
  ['ranks','Leaderboard','Ranks','Ranks',''],
] as const

export type Page = typeof destinations[number][0] | 'profile'

function current():Page {
  const hash = location.hash.slice(1)
  if (hash==='profile') return hash
  return destinations.find(([id])=>id===hash)?.[0] ?? 'live'
}

export function useDestination() {
  const [page, set] = useState(current)
  useEffect(() => {
    const update = () => set(current())
    window.addEventListener('hashchange', update)
    return () => window.removeEventListener('hashchange', update)
  }, [])
  useEffect(()=>{
    const title = destinations.find(([id])=>id===page)?.[1] ?? 'Fan profile'
    document.title = title+' · Krikbuzz Live'
    window.scrollTo(0,0)
  },[page])
  return page
}

export function Navigation({ page, variant }: {page:Page; variant:'top'|'switch'|'bottom'}) {
  const desktop = variant === 'top'
  return <nav className={variant === 'bottom' ? 'dock' : 'segments '+variant}
    aria-label={desktop ? 'Primary navigation' : variant==='bottom' ? 'Mobile navigation' : 'Match sections'}>
    {destinations.map(([key,title,short,label,icon]) =>
      <a key={key} onClick={event=>{
        if (!event.ctrlKey && !event.metaKey && location.hash==='#'+key) {
          event.preventDefault()
          window.scrollTo(0,0)
        }
      }} aria-current={key===page?'page':undefined} href={'#'+key}>
        {variant==='bottom' && (icon ? <span className="symbol" aria-hidden="true">{icon}</span> :
          <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
            <path d="M1 14V7h4V2h6v7h4v5H1Zm4-7v7m6-5v5"/>
          </svg>)}
        {desktop ? title : variant==='switch' ? short : label}
      </a>)}
  </nav>
}
