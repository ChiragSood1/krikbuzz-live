import { expect, test } from '@playwright/test'

test('responsive navigation shares one connection, preserves input and fits every viewport', async ({page})=>{
  test.setTimeout(65000)
  let connections=0
  page.on('websocket', socket=>{ if(socket.url().includes('/ws?')) connections++ })
  await page.emulateMedia({reducedMotion:'reduce'})
  await page.goto('/')
  await expect(page.locator('[data-connection=Live]')).toBeVisible()
  await page.evaluate(()=>document.fonts.ready)
  const question=page.getByLabel('Match question')
  await question.fill('Who is on strike?')
  const sizes=[320,360,375,390,430,768,844,1024,1280,1440,1920]
  for(const width of sizes) {
    await page.setViewportSize({width,height:width===844 ? 390 : 884})
    const mobile=width<1024
    const nav=mobile?'.dock':'.top'
    const paths=['card','predict','ranks','live']
    for(const path of paths) {
      const link=page.locator(nav+' a[href="#'+path+'"]')
      await link.focus()
      await page.keyboard.press('Enter')
      await expect(link).toHaveAttribute('aria-current','page')
      await expect(page.locator('#'+path)).toBeVisible()
      if(mobile) {
        await expect(page.locator('.segments.switch a[href="#'+path+'"]')).toHaveAttribute('aria-current','page')
        await expect(page.locator('.dock')).toBeInViewport()
      }
      expect(await page.evaluate(()=>document.documentElement.scrollWidth),width+' '+path).toBe(width)
      const overflow=await page.evaluate(()=>Array.from(document.querySelectorAll<HTMLElement>(
        '.team,.bar,.choices,.match,.segments,.account,.topbar,.feed,.players,.community,.feature,table,form'
      )).filter(e=>e.offsetWidth && e.scrollWidth>e.clientWidth+1).map(e=>e.className||e.tagName))
      expect(overflow,width+' '+path).toEqual([])
    }
    await expect(question).toHaveValue('Who is on strike?')
  }
  await page.setViewportSize({width:390,height:884})
  await page.locator('.switch a[href="#card"]').click()
  await expect(page.locator('.dock a[href="#card"]')).toHaveAttribute('aria-current','page')
  await page.getByRole('button',{name:/Match Analytics/}).click()
  await expect(page.getByText('Wicket timeline',{exact:true})).toBeVisible()
  expect(connections).toBe(1)
})

test('the scoreboard and panels match the approved layout geometry',async({page})=>{
  await page.setViewportSize({width:1440,height:1319})
  await page.goto('/')
  await expect(page.locator('[data-connection=Live]')).toBeVisible()
  await page.evaluate(()=>document.fonts.ready)
  expect((await page.locator('.match').boundingBox())?.width).toBe(1232)
  await expect(page.locator('.players')).toBeHidden()
  await page.locator('.top a[href="#card"]').click()
  await expect(page.locator('.players')).toBeVisible()
  for (const [selector,width] of [['.players',712],['.trends',504]] as const)
    expect((await page.locator(selector).boundingBox())?.width).toBe(width)
  await page.locator('.top a[href="#live"]').click()
  await expect(page.locator('.match')).toBeVisible()
  await page.setViewportSize({width:390,height:884})
  expect((await page.locator('.match').boundingBox())?.width).toBe(358)
  await expect(page.locator('.segments.switch')).toBeVisible()
  await expect(page.locator('.dock')).toBeVisible()
  await expect(page.locator('.feed')).toBeVisible()
  await expect(page.locator('#ask')).toBeVisible()
  await expect(page.locator('.players')).toBeHidden()
})

test('AI Key uses the selected highlights for this game, not every commentary line',async({page,request})=>{
  const snapshot=await (await request.get('/api/matches/demo')).json()
  const {balls}=await (await request.get('/api/matches/demo/balls?since='+Math.max(0,snapshot.seq-96))).json()
  const current=balls.filter((b:{gameId:number;seq:number})=>b.gameId===snapshot.game.gameId && b.seq<=snapshot.seq)
  const ball=current.at(-1)
  expect(ball).toBeDefined()
  await page.route('**/api/matches/demo',route=>route.fulfill({json:snapshot}))
  await page.routeWebSocket('**/ws?*',socket=>socket.send(JSON.stringify({type:'score',snapshot})))
  await page.route('**/api/matches/demo/summaries',route=>route.fulfill({json:[
    {gameId:snapshot.game.gameId,innings:ball.innings,status:'Ready',highlights:[{text:'Selection',ball}]}
  ]}))
  await page.route('**/api/matches/demo/commentary',route=>route.fulfill({json:{enabled:true,
    lines:current.map((b:{seq:number})=>({matchId:'demo',seq:b.seq,line:'Recorded test',status:'READY'}))}}))
  await page.goto('/')
  await page.getByLabel('Filter deliveries').selectOption('AI Key')
  await expect(page.locator('.feed li')).toHaveCount(1)
  await expect(page.locator('.feed li')).toHaveAttribute('data-seq',String(ball.seq))
  await page.getByLabel('Commentary style').selectOption('Analytical')
  await expect(page.locator('.feed li')).toContainText('Analytical template')
})
