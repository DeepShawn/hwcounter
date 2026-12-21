// 独立账号和浏览器存储，各项写操作只进入模拟的云端。
const assert = require('node:assert/strict');
module.exports = async function teacherTools(browser, base, seed, out) {
  const ctx = await browser.newContext({ viewport: { width: 360, height: 800 }, hasTouch:true, serviceWorkers:'block', acceptDownloads:true });
  const page = await ctx.newPage();
  page.setDefaultTimeout(6000);
  const errors = [];
  page.on('pageerror', (err) => { errors.push(err.message); console.error(err.stack); });
  page.on('dialog', (d) => d.accept());
  let remote = structuredClone(seed); let version = 1; let publicChanges = 0;
  await ctx.addInitScript(() => {
    localStorage.setItem('hw.onboarded','1');
    localStorage.setItem('hw.cloud.session',JSON.stringify({ accessToken:'mock', expiresAt:Date.now()+3600000, userId:'tools', email:'tools@example.com' }));
  });
  await ctx.route(/supabase\.co/, (route) => {
    const req = route.request(); const { pathname } = new URL(req.url());
    if (req.method() === 'PATCH') publicChanges++;
    if (pathname.endsWith('/hw_me')) return route.fulfill({json:{role:'admin',user_id:'tools'}});
    if (pathname.endsWith('/hw_push')) { remote = req.postDataJSON().p_data; return route.fulfill({json:[{version:++version}]}); }
    if (pathname.endsWith('/hw_snapshots')) return route.fulfill({json:[{ data:remote,version,updated_at:new Date().toISOString(),public_read:false }]});
    return route.fulfill({status:404,json:{}});
  });
  const click = (name) => page.getByRole('button',{name,exact:true}).first().click();
  const seg = (name) => page.getByRole('tab',{name,exact:true}).first().click();
  const back = async () => { await page.goBack(); await page.waitForTimeout(80); };
  const tab = (label) => page.locator('.tabbar').getByText(label,{exact:true}).click();
  const wide = async (label) => assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth + 1), label + ' 页面超宽');
  const current = () => page.evaluate(() => JSON.parse(localStorage.getItem('hw.data')).classes[0]);
  try {
    await page.goto(base);
    await click('草稿箱'); assert.equal(publicChanges,0); await click('新建草稿');
    await page.locator('input[aria-label="张锦宇 备注"]').fill('本机');
    await page.getByLabel('张锦宇',{exact:true}).selectOption('EXCELLENT');
    await click('首字母 / 语音'); await page.fill('textarea','zjy 02'); await click('匹配名单');
    await page.getByText('登记 2 人',{exact:true}).waitFor(); await click('登记 2 人');
    await click('座位'); await click('第 1 排'); await click('名单');
    assert.equal((await current()).assignments.length,seed.classes[0].assignments.length);
    await click('立即上传'); await back();
    assert.equal((await current()).assignments.at(-1).statuses.s1,'SUBMITTED');
    assert.equal((await current()).assignments.at(-1).comments.s0,'本机');
    console.log('✓ 草稿、语音首字母、座位整排登记、上传');
    await click('座位表'); await click('旋转讲台'); await page.locator('.seat').first().click(); await page.locator('.seat').nth(1).click(); await click('保存座位表');
    assert.equal((await current()).seating.frontAtTop,false);
    await wide('座位表'); await back();
    await click('统计表识别');
    await page.fill('textarea','姓名\t周一\t周二\n张锦宇\t✓\t×\n李子涵\t迟\t优'); await click('识别并预览'); await click('保存 2 份草稿');
    await page.getByText('高一(3)班 · 2 份').waitFor(); await back(); await back();
    await page.locator('.home-metric').filter({hasText:'考试'}).click(); await click('导入考试成绩');
    await page.fill('textarea','学号\t姓名\t英语\t物理\n01\t张锦宇\t0\t缺考\n02\t李子涵\t98\t115'); await click('识别并预览');
    await wide('考试导入'); await click('确认导入 2 场考试');
    const exams = (await current()).exams;
    assert.equal(exams.at(-2).scores.s0,0); assert.equal(exams.at(-1).fullScore,120); assert.deepEqual(exams.at(-1).absent,['s0']);
    await page.locator('.cell').filter({hasText:'物理'}).first().click();
    await click('多选成绩'); await click('选中未录入'); await click('记为缺考 · 10');
    assert.equal((await current()).exams.at(-1).absent.length,11);
    await back(); await back();
    console.log('✓ 调座、统计表、多场成绩导入和批量缺考');
    await click('批量加减分'); await click('第1组 4'); await page.getByLabel('张锦宇 分值').fill('3'); await click('确认调整 4 人');
    assert.equal((await current()).scores.find((r) => r.reason === '批量加减分' && r.studentId === 's0').delta,3);
    await tab('积分'); await seg('小组榜'); await wide('小组榜');
    await seg('催交榜'); await seg('全部'); await wide('催交榜'); await seg('排行榜'); await click('按学号查看'); await click('积分流水');
    await page.locator('.doc-scroll').first().waitFor(); await wide('积分流水'); await back();
    await click('积分结算'); await click('确认结算'); await page.waitForSelector('.doc-section');
    assert.equal((await current()).settlements.length,1); await click('撤销结算'); await back();
    assert.equal((await current()).settlements.length,0);
    await click('每月定期重置'); await click('保存重置计划'); await back();
    await tab('名单'); await page.locator('.cell').filter({hasText:'张锦宇'}).first().click(); await click('个人分析报告');
    await page.waitForSelector('.doc-scroll[aria-label="积分流水"]'); await wide('个人报告'); await back(); await back();
    console.log('✓ 条件批量计分、流水、结算和撤销、定期重置、个人报告');
    await tab('设置'); await click('惩戒强度'); await click('Ultra'); await click('保存当前规则到此档'); await click('移到左侧'); await click('应用规则'); await back();
    await click('详细计分规则');
    for (const label of ['考试计分','组长奖惩','小组对抗','信誉分','积分结算']) { await click(label); await wide(label); }
    await back(); await click('数据与备份'); await click('立即备份到本机'); await page.waitForSelector('.cell:has-text("点按恢复")'); await back();
    await click('识别与语音'); await click('保存识别设置'); await back();
    await tab('首页'); await page.locator('.home-records .cell').filter({hasText:'练习12'}).first().click(); await wide('作业');
    await seg('小组'); await click('多选'); await click('选中本组'); await click('退出多选'); await wide('按组登记');
    await seg('座位'); await page.locator('.seat-grid .stu').first().waitFor(); await wide('座位视图'); await seg('网格');
    for (const label of ['拍照识别','侧面学号','按座位登记','数本数','数试卷']) {
      if (!await page.getByRole('button',{name:label,exact:true}).count()) await page.locator('.tool-extra summary').click();
      await click(label); await wide(label); await back(); }
    await click('拍照识别');
    await page.evaluate(async () => {
      const { qrLabels } = await import('./js/outputs.js');
      const text = await qrLabels({name:'模拟班',students:[{name:'示例',no:'01'}]});
      const img = new Image(); img.src = new DOMParser().parseFromString(text,'text/html').querySelector('img').src;
      await img.decode();
      const canvas = document.createElement('canvas'); canvas.width = canvas.height = 480;
      const ctx = canvas.getContext('2d');
      ctx.fillStyle='#fff'; ctx.fillRect(0,0,480,480);
      const draw=()=>ctx.drawImage(img,80,80,320,320);
      draw();
      navigator.mediaDevices.getUserMedia = async () => {
        window.framesForTest = canvas.captureStream(5);
        window.frameTimer = setInterval(draw,200);
        return window.framesForTest;
      };
    });
    await click('实时扫描二维码');
    await page.getByText('识别 1 人 · 已选 1 人').waitFor();
    await click('01 张锦宇'); await page.waitForTimeout(850);
    assert.ok(await page.getByText('识别 1 人 · 已选 0 人').isVisible());
    await click('暂停扫描');
    assert.ok(await page.evaluate(() => { clearInterval(window.frameTimer); return window.framesForTest.getVideoTracks()[0].readyState === 'ended'; }));
    await back();
    console.log('✓ 实时扫码识别、去重、手动取消、暂停关闭摄像头');
    await click('分享与导出');
    for (const label of ['本次 Excel','统计名单 Excel','本次 CSV','生成战报海报','导出全班总表 Excel']) {
      const [d] = await Promise.all([page.waitForEvent('download'),page.getByText(label,{ exact:true }).first().click()]);
      assert.ok((await d.path()) && !(await d.failure()));
    }
    const codes = await page.evaluate(async () => {
      const {qrLabels} = await import('./js/outputs.js');
      const {scanCodes,canvasOf} = await import('./js/scan.js');
      const doc = new DOMParser().parseFromString(await qrLabels({name:'一班',students:[{name:'同学',no:'0123'}]}),'text/html');
      const img = new Image(); img.src = doc.querySelector('img').src; await img.decode();
      return (await scanCodes(canvasOf(img))).map((row) => row.text);
    });
    assert.deepEqual(codes,['HW:0123']);
    console.log('✓ 惩戒预设、计分设置、备份、识别入口、五种作业导出和二维码回读');
    await back(); await back(); await tab('名单'); await click('导入名单');
    await page.locator('.ed-sheet textarea').fill(JSON.stringify({ className:'示例新班级',students:[{name:'测试同学',no:'011'}] }));
    await seg('新建班级'); await click('导入 1 人');
    await page.getByText('测试同学',{exact:true}).first().waitFor();
    assert.equal((await current()).students.length,seed.classes[0].students.length);
    console.log('✓ 从名单新建班级，保留已有班级');
    await page.setViewportSize({width:320,height:795});
    await page.evaluate(() => {
      const prev = JSON.parse(localStorage.getItem('hw.view') || '{}');
      localStorage.setItem('hw.view', JSON.stringify({...prev,classId:'c1',design:'native'}));
    });
    await page.reload();
    const fits = (selector) => page.locator(selector).evaluate((el) => el.firstElementChild.offsetWidth <= el.clientWidth + 1);
    await page.locator('.home-records .cell').filter({hasText:'练习12'}).first().tap();
    const seat = page.getByRole('radio',{name:'座位',exact:true});
    await seat.waitFor();
    assert.ok(await fits('.roster-layout .native-segments'));
    await seat.tap(); await page.locator('.seat-grid .stu').first().waitFor(); await back();
    await page.locator('.lg-tab-bar').getByRole('tab',{name:'积分'}).tap();
    const flow = page.getByRole('radio',{name:'加减分记录',exact:true});
    await flow.waitFor(); assert.ok(await fits('.score-modes .native-segments'));
    await flow.tap(); await page.locator('.cell:has-text("课堂表现好")').first().waitFor();
    assert.equal(await page.locator('.ed-sheet').count(),0);
    await page.getByRole('radio',{name:'催交榜',exact:true}).tap();
    await page.getByText('本轮从每位同学最近一次积分重置开始').waitFor();
    console.log('✓ 原生 LiquidUI 小屏四项完整可见，切换积分榜不误触流水');
    assert.deepEqual(errors,[]);
  } catch (err) {
    await page.screenshot({path:out + '/teacher-failure.png'});
    console.error((await page.locator('body').innerText()).slice(0,500));
    throw err;
  } finally { await ctx.close(); }
};
