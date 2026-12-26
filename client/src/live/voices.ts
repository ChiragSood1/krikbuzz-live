import type { Ball } from './model'

export const voices = ['Professional','Hinglish','High Energy','Analytical','Gen Z']
export function preferredVoice() {
  try {
    const value=localStorage.getItem('commentaryVoice')
    if (value && voices.includes(value)) return value
  } catch { /* Storage is optional. */ }
  return 'Professional'
}

// Adapt the model's shared emphasis. The wording below is a labelled template.
export function adapt(b:Ball,line:string,voice:string) {
  if (voice==='Professional') return line
  const score=b.battingTeam+' '+b.score.runs+'/'+b.score.wickets
  const action=b.wicketType || (b.outcome.kind!=='BAT' ? b.outcome.kind.replaceAll('_',' ') :
    b.batRuns===6?'Six':b.batRuns===4?'Four':b.runs===0?'Dot ball':b.runs+(b.runs===1?' run':' runs'))
  const focus=line.startsWith(score)?score+' · '+action:action+' · '+score
  const chase=b.score.target!==null && !b.inningsComplete
  const context=chase ? b.score.runsNeeded+' off '+b.score.ballsRemaining : b.score.overs+' ov'
  switch (voice) {
    case 'Hinglish': {
      const call=b.wicketType?'Wicket gir gaya!':b.batRuns===6?'Chhakka!':b.batRuns===4?'Chauka!':
        !b.runs?'Koi run nahi':b.runs+' run mile'
      return call+' '+score+(chase?' · '+b.score.ballsRemaining+' gendon mein '+b.score.runsNeeded+' chahiye':'')
    }
    case 'High Energy': return focus+'! '+context
    case 'Analytical': return focus+' · CRR '+b.score.runRate.toFixed(2)+' · '+context
    case 'Gen Z': return (b.wicketType?'Plot twist! ':b.batRuns>=4?'Big hit energy! ':b.runs?'Keep it moving. ':'No freebies. ')+focus
    default: return line
  }
}
