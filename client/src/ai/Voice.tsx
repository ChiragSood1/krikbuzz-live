import { useEffect, useRef, useState } from 'react'

type Recognition = {
  lang: string
  start(): void
  abort(): void
  onresult(event: { results: { transcript: string }[][] }): void
  onerror(event: { error: string }): void
  onend(): void
}
type Engine = new () => Recognition

export function Voice({ enabled, edit }: { enabled: boolean; edit: (s: string) => void }) {
  const browser = window as Window & { SpeechRecognition?: Engine; webkitSpeechRecognition?: Engine }
  const Engine = browser.SpeechRecognition ?? browser.webkitSpeechRecognition
  const active = useRef<Recognition | null>(null)
  const [listening, listen] = useState(false)
  const [notice, say] = useState('')
  function cancel() {
    const previous = active.current
    active.current = null
    previous?.abort()
    listen(false)
    say('')
  }
  useEffect(() => {
    if (!enabled) cancel()
    return () => { active.current?.abort() }
  }, [enabled])
  if (!Engine) return <p>Voice unavailable here. Type your question instead.</p>
  function start() {
    if (!Engine) return
    try {
      const mic = new Engine()
      active.current = mic
      mic.lang = 'en-IN'
      mic.onresult = e => {
        if (active.current !== mic) return
        edit(e.results[0]![0]!.transcript.slice(0,240))
        say('Review your question before asking.')
      }
      mic.onerror = e => {
        if (active.current === mic) say(e.error.includes('not-allowed')
          ? 'Microphone permission denied. Allow access or type.' : 'Voice unavailable. Retry or type.')
      }
      mic.onend = () => {
        if (active.current === mic) {
          active.current = null
          listen(false)
          say(old => old || 'No speech detected. Retry or type.')
        }
      }
      say('')
      listen(true)
      mic.start()
    } catch { cancel(); say('Unable to start. Retry or type.') }
  }
  return <p><button disabled={!enabled} aria-pressed={listening} className="voice"
    onClick={listening ? cancel : start}> <span aria-hidden="true" className="symbol">mic</span><span className={listening?'':'sr-only'}>{listening ? 'Listening · Cancel' : 'Voice question'}</span></button>
    <span role="log" aria-label="Voice input"> {notice}</span></p>
}
