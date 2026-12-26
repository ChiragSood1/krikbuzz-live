import { test,expect } from '@playwright/test'
import { moments } from '../src/live/Timeline'
import type { Ball } from '../src/live/model'

test('no-ball on ball six stays in the over and crossing milestones share one moment',()=>{
  const rows = [4,6,6,6,2,1,0].map((runs,i)=>({
    innings:2,seq:i+1,ballInOver:Math.min(i+1,6),legal:i!==5,
    runs,batRuns:i===5?0:runs,strikerId:'A',score:{runsNeeded:10,wickets:1},
    ...(i===6 ? {result:{by:'RUNS'},wicketType:'CAUGHT',inningsComplete:true} : {}),
  })) as Ball[]
  expect(moments(rows.slice(0,6))[0]?.labels).toEqual(['25 partnership'])
  expect(moments(rows)[0]?.labels).toEqual(['First wicket','Innings complete','Winning ball','Most expensive completed over · 25'])
  expect(moments(rows).at(-1)?.labels).toEqual(['First boundary'])
})

import { adapt } from '../src/live/voices'
test('a four-run wide is not called a boundary in a style template',()=>{
  const b={battingTeam:'PUN',batRuns:0,runs:4,outcome:{kind:'WIDE'},score:{runs:11,wickets:0,overs:'0.4',target:null}} as Ball
  expect(adapt(b,'4 wides','Professional')).toBe('4 wides')
  expect(adapt(b,'4 wides','Hinglish')).toEqual('4 run mile PUN 11/0')
  expect(adapt(b,'4 wides','Gen Z')).toContain('WIDE')
})
