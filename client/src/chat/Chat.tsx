import { useState } from 'react'
import { useChat } from './useChat'
import './chat.css'

export type FanProps = { live: boolean; events: EventTarget; token?: string; signIn: () => void }

export function Chat({ live, events, token, signIn }: FanProps) {
  const [draft, write] = useState('')
  const { messages, error, retry, busy, notice, send } = useChat(events, live, token)
  return <section className="chat" id="chat" aria-label="Fan chat">

    {error ? <p>{error} <button onClick={retry}>Retry chat</button></p>
      : !messages.length && <p>No messages yet.</p>}
    <ol aria-label="Latest messages first" aria-live="polite" aria-relevant="additions" tabIndex={0}>
      {[...messages].reverse().map(m => <li key={m.id}><span><b>{m.name}</b> {m.text}</span>
        {m.createdAt && <time className="mono">{new Date(m.createdAt).toLocaleTimeString('en-GB',{hour:'2-digit',minute:'2-digit'})}</time>}</li>)}
    </ol>
    {!live && <p>Chat paused until you reconnect.</p>}
    {token ? <form onSubmit={async e => {
      e.preventDefault()
      if (await send(draft)) write('')
    }}>
      <input aria-label="Chat message" placeholder="Add to discussion…" value={draft} maxLength={280}
        disabled={busy || !live} onChange={e => write(e.target.value)} />
      <button disabled={busy || !live || !draft.trim()}>Post</button>
    </form> : <button disabled={!live} onClick={signIn}>Sign in to chat</button>}
    <p aria-live="polite">{notice}</p>
  </section>
}
