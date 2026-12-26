import { Voice } from "./Voice"
import { useState } from 'react'
import { useQuestion } from './useQuestion'

const examples = ['Who is the highest scorer?', 'Which over was the most expensive?',
  'What happened in the last two overs?', 'What is the required run rate?']

export function Ask({ live }: { live: boolean }) {
  const [question, edit] = useState('')
  const { response, busy, error, ask } = useQuestion()
  return <section className="feature" id="ask" aria-label="Ask the match">
    <h2>Ask the match</h2>
    <p>AI finds the statistic. The scorebook supplies the answer.</p>
    <Voice enabled={live && !busy} edit={edit} />
    <form onSubmit={event => { event.preventDefault(); void ask(question) }}>
      <input aria-label="Match question" placeholder="Who is the top scorer?"
        maxLength={240} value={question} onChange={e => edit(e.target.value)} disabled={busy} />
      <button disabled={!live || busy || !question.trim()}>Ask</button>
    </form>
    <details>
      <summary>Try a question</summary>
      {examples.map(example => <p key={example}><button disabled={busy || !live}
        onClick={() => { edit(example); void ask(example) }}>{example}</button></p>)}
    </details>
    {!live && <p>Questions resume when connected.</p>}
    <div aria-live="polite" aria-atomic="true">{busy ? 'Checking the scorebook…' : error || response?.answer}</div>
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
  </section>
}
