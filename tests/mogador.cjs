const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('fs');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME||undefined});
 try{
 for(const [width,height] of [[1200,750],[390,820]]){
 const page=await browser.newPage({viewport:{width,height}});
 page.setDefaultTimeout(5000);const errors=[];
 page.on('pageerror',e=>{errors.push(e.message);console.error(e)});
 await page.route('https://appassets.androidplatform.net/mogador/*',r=>r.fulfill({path:'app/src/main/assets/mogador/'+r.request().url().split('/').pop()}));
 await page.addInitScript(()=>{window.events=[];window.Panel={post:x=>events.push(JSON.parse(x))}});
 await page.goto('https://appassets.androidplatform.net/mogador/index.html');
 await page.evaluate(()=>{
  receive('restore','{"quiet":false}');receive('visible','yes');
  receive('weather','晴れ 12°C');receive('laundry','降水 20%');
  receive('snapshot',JSON.stringify({month:key(month()),notice:'お知らせ',events:[{d:key(month())+'-03',t:'09:00',s:'<img src=x>'}]}));
  receive('snapshot','broken');
 });
 assert.equal(await page.locator('.ev').innerText(),'09:00 <img src=x>');
 assert.equal(await page.locator('.ev img').count(),0);
 assert.equal(await page.evaluate(()=>document.body.scrollWidth<=innerWidth),true);
 await page.waitForFunction(()=>{const el=$('mog');return el.tagName==='VIDEO'&&el.videoWidth>0||el.tagName==='IMG'&&el.naturalWidth>0;});
 assert.equal(await page.evaluate(()=>{const el=$('mog');return el.tagName==='VIDEO'?el.muted&&el.loop&&el.autoplay&&el.videoWidth>0:el.naturalWidth===738;}),true);
 await page.evaluate(()=>receive('notice_result','重要なお知らせ'));
 await page.click('#notice');
 assert.equal(await page.locator('#cardfull').innerText(),'重要なお知らせ');
 await page.fill('#noticeprompt','重要メールを確認');
 await page.selectOption('#noticeinterval','30');
 await page.click('#noticenow');
 assert.equal(await page.evaluate(()=>events.filter(e=>e.type==='notice').at(-1).value),'重要メールを確認');
 await page.click('#cardclose');
 assert.equal(await page.locator('#notice').evaluate(el=>getComputedStyle(el).webkitLineClamp),'3');
 await page.screenshot({path:'/tmp/mog'+width+'.png'});
 await page.evaluate(()=>{const original=window.confirm;window.confirm=()=>true;try{if(confirmAction('expired',Date.now()-1))throw Error('expired command accepted');}finally{window.confirm=original;}});
 await page.click('#convmode');
 await page.evaluate(()=>{
   handle('会議資料を確認',false);handle('モガドール、おはよう',false);handle('モガドール、おはよう',false);
   handle('電気を消して',false);handle('エアコン冷房25度',false);handle('電気を消してはいけない',false);
   receive('reply_muse','おはよう');
   receive('inbox',JSON.stringify({id:'removed-alarm',type:'ALARM_SET',expires:Date.now()+60000,value:'07:30'}));
   const envelope=JSON.stringify({id:'one',type:'SPEAK',expires:Date.now()+60000,value:'テスト'});
   receive('inbox',envelope);receive('inbox',envelope);
   receive('inbox',JSON.stringify({id:'old',expires:0,type:'SPEAK',value:'無効'}));
 });
 await page.click('#options');
 await page.fill('#speechprompt','何か話して');
 await page.selectOption('#speechinterval','15');
 await page.click('#speechnow');
 assert.equal(await page.evaluate(()=>events.filter(e=>e.type==='periodicSpeech').at(-1).value),'何か話して');
 await page.click('#done');
 await page.evaluate(()=>{receive('speech_result','NO_SPEECH');receive('speech_result',' NO_SPEECH。 ');receive('speech_result','NO_SPEECH!');receive('speech_result','定期発話テスト');});
 await page.evaluate(()=>{
  const old=window.Date;
  try{
   state.quiet=true;state.speechLast=0;
   window.Date=class extends old{constructor(...a){super(...(a.length?a:[2026,11,20,23,0,0]));}};
   const count=events.filter(e=>e.type==='periodicSpeech').length;
   tick();if(events.filter(e=>e.type==='periodicSpeech').length!==count)throw Error('night job issued');
   window.Date=class extends old{constructor(...a){super(...(a.length?a:[2026,11,21,6,30,0]));}};
   tick();if(events.filter(e=>e.type==='periodicSpeech').length!==count+1)throw Error('morning job missing');
  }finally{window.Date=old;state.quiet=false;}
 });
 await page.click('#actor');
 await page.fill('#prompt','予定');await page.click('#entry button');
 await page.click('[data-action="2"]');
 await page.click('[data-action="0"]');await page.click('[data-action="10"]');
 const ev=await page.evaluate(()=>events);
 assert.deepEqual(ev.filter(x=>x.type==='ask').map(x=>x.actor),['muse','chatgpt']);
 assert.deepEqual(ev.filter(x=>x.type==='device').map(x=>x.arg),['turnOff','25,2,1,on','turnOn']);
 assert.equal(ev.filter(x=>x.type==='refresh').length,1);
 assert.equal(ev.filter(x=>x.type==='alarm').length,0);
 assert.equal(await page.locator('#alarm,#time').count(),0);
 assert.deepEqual(ev.filter(x=>x.type==='speak').map(x=>x.value),['おはよう','テスト','定期発話テスト']);
 assert.deepEqual(errors,[]);console.log(width,'PASS');
 }
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
