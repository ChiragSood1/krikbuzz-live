export type Team = { id: string; name: string; players: { id: string; name: string }[] }
export type Score = {
  runs: number; wickets: number; overs: string; legalBalls: number; runRate: number
  target: number | null; runsNeeded: number | null; ballsRemaining: number; requiredRunRate: number | null
}
export type Batter = {
  playerId: string; runs: number; ballsFaced: number; fours: number; sixes: number
  strikeRate: number | null; dismissedBy: string | null
}
export type Bowler = {
  playerId: string; legalBalls: number; maidens: number; runs: number; wickets: number
  economy: number | null; wides: number; noBalls: number
}
type Innings = {
  battingTeam: string; score: Score; batting: Batter[]; bowling: Bowler[]; freeHit: boolean
  partnerships: { batterA: string; batterB: string; runs: number; legalBalls: number }[]
  extras: { wides: number; noBalls: number; byes: number; legByes: number }
}
type Result = { by: 'TIE' | 'RUNS' | 'WICKETS'; winner: string | null; margin: number }
export type Target = { gameId: number; innings: number; over: number }
export type Snapshot = {
  nextPrediction: Target | null
  id: string; seq: number; innings: number; score: Score
  strikerId: string | null; nonStrikerId: string | null; bowlerId: string | null
  game: { gameId: number; oversPerInnings: number; first: Team; second: Team
          innings: Innings[]; result: Result | null }
}
export type Ball = {
  type: 'ball'; matchId: string; seq: number; gameId: number; innings: number
  over: number; ballInOver: number; attemptInOver: number; battingTeam: string
  strikerId: string; bowlerId: string; freeHit: boolean; wicketType: string | null
  legal?:boolean; inningsComplete?:boolean; result?:Result | null; outcome: { kind: string }; runs: number; batRuns: number; score: Score
}
export type View = { savedAt?: number; schema?: number; snapshot: Snapshot; balls: Ball[] }
export const historySize = 256

export function valid(snapshot: Snapshot) {
  return snapshot?.id === 'demo' && Number.isSafeInteger(snapshot.seq) && snapshot.seq >= 0
    && snapshot.game?.innings?.length === snapshot.innings && [1, 2].includes(snapshot.innings)
    && snapshot.game.innings.every(i => i?.batting?.length === 11 && [5,7].includes(i.bowling?.length)
      && i.partnerships?.length && i.extras && Number.isInteger(i.score?.runs))
    && [11,12].includes(snapshot.game.first?.players?.length) && [11,12].includes(snapshot.game.second?.players?.length)
    && Number.isFinite(snapshot.score?.runRate)
}

// Stage received rows in memory. Only a matching authoritative score seals a checkpoint.
export class Replay {
  private cursor: number
  private recent: Ball[]

  constructor(view: View) {
    this.cursor = view.snapshot.seq
    this.recent = [...view.balls]
  }

  accept(ball: Ball) {
    if (ball.matchId !== 'demo' || !Number.isSafeInteger(ball.seq)) throw Error('Invalid stream')
    if (ball.seq <= this.cursor) return
    if (ball.seq !== this.cursor + 1) throw Error('Missing ball')
    this.recent.push(ball)
    if (this.recent.length > historySize) this.recent.shift()
    this.cursor = ball.seq
  }

  seal(snapshot: Snapshot): View {
    if (!valid(snapshot) || snapshot.seq !== this.cursor) throw Error('Unconfirmed score')
    return { snapshot, balls: [...this.recent] }
  }
}
