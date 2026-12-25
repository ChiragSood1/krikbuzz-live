import { useEffect, useRef, useState } from 'react'
import { api, ApiError } from '../api'

type Message = { id: number; name: string; matchId: string; text: string; createdAt: string }

export function useChat(events: EventTarget, live: boolean, token?: string) {
  const [messages, display] = useState<Message[]>([])
  const [error, fail] = useState('')
  const [attempt, reload] = useState(0)
  const cursor = useRef<number | null>(null)
  const [busy, sending] = useState(false)
  const [notice, inform] = useState('')
  const request = useRef<{ text: string; id: string } | null>(null)

  useEffect(() => {
    if (!live) return
    const controller = new AbortController()
    const signal = controller.signal
    let syncing = false
    let again = false
    function apply(batch: Message[]) {
      if (signal.aborted || !batch.length) return
      const accepted: Message[] = []
      for (const message of batch) {
        if (message.matchId !== 'demo' || message.id <= (cursor.current ?? 0)) continue
        if (cursor.current !== null && message.id !== cursor.current + 1) {
          again = true
          break
        }
        accepted.push(message)
        cursor.current = message.id
      }
      display(old => [...old, ...accepted].slice(-100))
    }
    async function recover() {
      if (syncing) { again = true; return }
      syncing = true
      fail('')
      try {
        do {
          again = false
          const page = await api<Message[]>(cursor.current === null ? '/chat' : '/chat?since=' + cursor.current,
            undefined, undefined, signal)
          if (signal.aborted) return
          apply(page)
          cursor.current ??= 0
          if (page.length === 100) again = true
        } while (again)
      } catch {
        if (!signal.aborted) fail('Could not load messages.')
      } finally { syncing = false }
    }
    function message(event: Event) {
      const row = (event as CustomEvent<Message>).detail
      if (syncing || cursor.current === null || row.id > cursor.current + 1) void recover()
      else apply([row])
    }
    events.addEventListener('chat', message)
    void recover()
    return () => { controller.abort(); events.removeEventListener('chat', message) }
  }, [events, live, attempt])

  async function send(text: string) {
    if (!live || !token || busy || !text.trim()) return false
    if (request.current?.text !== text) request.current = { text, id: crypto.randomUUID() }
    sending(true)
    inform('Checking message…')
    try {
      await api('/chat', token, { text }, undefined, { 'Idempotency-Key': request.current.id })
      request.current = null
      inform('')
      reload(n => n + 1)
      return true
    } catch (e) {
      const status = e instanceof ApiError ? e.status : 0
      if (status && status !== 409) request.current = null
      inform(status === 422 ? 'Message blocked. Please keep the conversation respectful.' :
        status === 429 ? 'Five messages in ten seconds. Wait a few seconds to try again.' :
        status === 503 ? 'Moderation unavailable. Your message was not published.' :
        status === 400 ? 'Use 1–280 characters on one line.' :
        'Delivery unconfirmed. Check the chat before retrying.')
      return false
    } finally { sending(false) }
  }
  return { messages, busy, send, notice, error, retry: () => reload(n => n + 1) }
}
