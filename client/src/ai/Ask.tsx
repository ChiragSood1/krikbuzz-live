import { Voice } from "./Voice"
import { useState } from 'react'
import { useQuestion } from './useQuestion'

const examples = [
  ['Top scorer?', 'Who is the highest scorer?'],
  ['Last 2 overs?', 'What happened in the last two overs?'],
  ['Best bowler?', 'Who has the most wickets?'],
  ['Runs needed?', 'How many runs are needed to win?'],
] as const

export function Ask({ live, context }: { live: boolean; context:string }) {
  const [question, edit] = useState('')
  const { response, busy, error, ask } = useQuestion()
  return <section className="feature" id="ask" aria-label="Ask the match">
    <div className="bar"><h2><span className="symbol accent" aria-hidden="true">auto_awesome</span> Ask the Match</h2>
      <Voice enabled={live && !busy} edit={edit} /></div>
    <div className="suggestions">{examples.map(([label,example])=>
      <button key={label} disabled={busy || !live} aria-pressed={example===question}
        onClick={() => { edit(example); void ask(example) }}>{label}</button>)}</div>
    {!live && <p>Questions resume when connected.</p>}
    <div className="answer">
      <div aria-live="polite" aria-atomic="true">{busy ? 'Checking the scorebook…' : error || response?.answer || context}</div>
    {response && <>
      <p>Game {response.gameId} · As of delivery #{response.asOfSeq}</p>
      {response.evidence.length > 0 && <details>
        <summary>Inspect deliveries ({response.evidence.length})</summary>
        <ol tabIndex={0} aria-label="Answer evidence">{response.evidence.map(row =>
          <li key={row.seq}>
            <b>#{row.seq}</b> · I{row.innings} · Over {row.over} · Attempt {row.attempt}
            <p>{row.bowler} to {row.batter} · {row.outcome.replaceAll('_', ' ')} · +{row.runs}
              {row.batRuns !== row.runs && ' (' + row.batRuns + ' off bat)'} · {row.score}</p>
          </li>)}</ol>
      </details>}
    </>}
    </div>
    <form onSubmit={event => { event.preventDefault(); void ask(question) }}>
      <input aria-label="Match question" placeholder="Ask about players, overs or pace…"
        maxLength={240} value={question} onChange={e => edit(e.target.value)} disabled={busy} />
      <button className="primary" disabled={!live || busy || !question.trim()}>Ask</button>
    </form>
  </section>
}
