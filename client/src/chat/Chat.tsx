import { useEffect, useLayoutEffect, useRef, useState } from 'react'
import { useChat } from './useChat'
import './chat.css'

export type FanProps = { live: boolean; events: EventTarget; token?: string; signIn: () => void }
type Mode = 'open' | 'minimized' | 'closed'

export function Chat({ live, events, token, signIn }: FanProps) {
  const [mode, setMode] = useState<Mode>(()=>location.hash==='#chat'?'open':'minimized')
  const [draft, write] = useState('')
  const { messages, error, retry, busy, notice, send } = useChat(events, live, token)
  const panel = useRef<HTMLElement>(null)
  const list = useRef<HTMLOListElement>(null)
  const toggle = useRef<HTMLButtonElement>(null)
  const follow = useRef(true)
  const [seen, mark] = useState<number>()
  const latest = messages.at(-1)?.id
  const open = mode==='open'
  const unread = seen===undefined ? 0 : messages.filter(m=>m.id>seen).length

  useEffect(()=>{
    const legacy = () => { if(location.hash==='#chat') setMode('open') }
    window.addEventListener('hashchange',legacy)
    return ()=>window.removeEventListener('hashchange',legacy)
  },[])
  // Keep keyboard users' focused controls above the floating panel.
  useEffect(()=>{
    function reveal(event:FocusEvent) {
      const target=event.target
      const chat=panel.current
      if (!(target instanceof HTMLElement) || !chat || chat.contains(target) ||
          target.closest('dialog,header,.dock') || !target.matches(':focus-visible')) return
      const rect=target.getBoundingClientRect()
      const box=chat.getBoundingClientRect()
      if (rect.right>box.left && rect.bottom>box.top && rect.top<box.bottom)
        window.scrollBy(0,rect.bottom-box.top+12)
    }
    document.addEventListener('focusin',reveal)
    return ()=>document.removeEventListener('focusin',reveal)
  },[])
  useEffect(()=>{write('')},[token])
  useLayoutEffect(()=>{
    if (open && follow.current && list.current) {
      list.current.scrollTop=list.current.scrollHeight
      mark(latest)
    } else if (seen===undefined && latest!==undefined) mark(latest)
  },[open,latest,seen])

  function change(next:Mode) {
    follow.current=true
    setMode(next)
    toggle.current?.focus({preventScroll:true})
  }

  return <aside ref={panel} className="floating-chat" data-mode={mode}
    onKeyDown={e=>{if(open && e.key==='Escape') change('minimized')}}>
    <div className="chat-bar">
      <button ref={toggle} aria-expanded={open} aria-controls="chat"
        aria-label={(open?'Minimize':'Open')+' live chat'+(!open && unread?', '+unread+' unread':'')}
        onClick={()=>change(open?'minimized':'open')}>
        <span className="symbol" aria-hidden="true">forum</span>
        {mode!=='closed' && <>Live chat <i className="dot" data-live={live}/></>}
        {!open && unread>0 && mode!=='closed' && <b>{unread}</b>}
        {open && <span aria-hidden="true" className="minus">−</span>}
      </button>
      {mode!=='closed' && <button aria-label="Close live chat" onClick={()=>change('closed')}>
        <span className="symbol" aria-hidden="true">close</span>
      </button>}
    </div>
    <section className="chat" hidden={!open} id="chat" aria-label="Fan chat">
      {error && <p>{error} <button onClick={retry}>Retry chat</button></p>}
      <ol ref={list} aria-label="Live messages" aria-live="polite" aria-relevant="additions" tabIndex={0}
        onScroll={e=>{
          const el=e.currentTarget
          follow.current=el.scrollHeight-el.scrollTop-el.clientHeight<20
          if(follow.current) mark(latest)
        }}>
        {!messages.length && !error && <li className="chat-empty">No messages yet. Start the conversation.</li>}
        {messages.map(m => <li key={m.id}><span><b>{m.name}</b> {m.text}</span>
          {m.createdAt && <time className="mono">{new Date(m.createdAt).toLocaleTimeString('en-GB',{hour:'2-digit',minute:'2-digit'})}</time>}</li>)}
      </ol>
      {unread>0 && <button onClick={()=>{
        follow.current=true
        if(list.current) list.current.scrollTop=list.current.scrollHeight
        mark(latest)
      }}>New messages ↓</button>}
      {!live && <p>Chat paused until you reconnect.</p>}
      {token ? <form onSubmit={async e => {
        e.preventDefault()
        if (await send(draft)) write('')
      }}>
        <input aria-label="Chat message" placeholder="Add to discussion…" value={draft} maxLength={280}
          disabled={busy || !live} onChange={e => write(e.target.value)} />
        <button className="primary" disabled={busy || !live || !draft.trim()}>Post</button>
      </form> : <button className="primary" disabled={!live} onClick={signIn}>Sign in to chat</button>}
      {notice && <p aria-live="polite">{notice}</p>}
    </section>
  </aside>
}
