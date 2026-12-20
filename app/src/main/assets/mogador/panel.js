'use strict';
const $=id=>document.getElementById(id);
const post=(type,value='',extra={})=>Panel.post(JSON.stringify({type,value,...extra}));
let state={actor:'muse',conv:true,history:[],months:{},notice:'未更新',seen:[],quiet:true};
let visible=false,always=false,voice='idle',last='',sent=0,spoken='',thinking=0,monthOffset=0,temp=24,parts=[],manual=false;
let pending='',timer,wakeUntil=0;
const label=()=>state.actor==='muse'?'モガドール':'チャッピー';
const save=()=>post('save',JSON.stringify(state));
const note=s=>$('updated').textContent=s;
const pad=n=>String(n).padStart(2,'0');
function controls(){
 $('actor').textContent='会話先　'+label();
 $('always').textContent='常時待受　'+(always?'ON':'OFF');
 $('convmode').textContent='会話モード　'+(state.conv?'ON':'OFF');
 $('morning').checked=!!state.morning;$('quiet').checked=state.quiet!==false;
 $('notice').textContent=state.notice;
 $('mic').textContent=voice!=='idle'||always?'停止':'話しかける';
}
function log(who,t){
 state.history.push({who,t:t.slice(0,500),at:new Date().toLocaleString('ja-JP')});
 state.history=state.history.slice(-50);save();
}
function say(text,who='端末'){
 spoken=text.slice(0,500);
 $('msg').textContent=spoken;
 log(who,spoken);if(visible)post('speak',spoken);
}
function historyPanel(){
 const p=$('histpanel');p.style.display=p.style.display==='none'?'block':'none';
 $('histlist').replaceChildren();
 for(const h of state.history.slice().reverse()){
  const el=document.createElement('p');el.className='card';el.textContent=h.at+'　'+h.who+'　'+h.t;$('histlist').append(el);
 }
}
function month(){
 const n=new Date();return new Date(n.getFullYear(),n.getMonth()+monthOffset,1);
}
function key(d){return d.getFullYear()+'-'+pad(d.getMonth()+1)}
function calendar(){
 const d=month(),k=key(d),grid=$('calgrid'),events=state.months[k]||[];
 $('caltitle').textContent=k;
 $('detail').textContent=state.months[k]?'日付をタップして詳細表示':'未取得 · 更新で両カレンダーを照会';
 grid.replaceChildren();
 const cell=(cls,text,container=grid)=>{
  const el=document.createElement('div');el.className=cls;el.textContent=text;container.append(el);return el;
 };
 for(const day of '日月火水木金土')cell('dow',day);
 for(let i=0;i<d.getDay();i++)cell('','');
 while(key(d)===k){
  const day=d.getDate(),date=k+'-'+pad(day);
  const items=events.filter(e=>e.d===date).map(e=>(e.t+' '+e.s).trim());
  const el=cell('day'+(d.toDateString()===new Date().toDateString()?' today':''),day);
  items.slice(0,2).forEach(s=>cell('ev',s,el));
  if(items.length>2)cell('ev','+'+(items.length-2)+'件',el);
  el.onclick=()=>$('detail').textContent=date+'　'+(items.join('\n')||(state.months[k]?'予定なし':'未取得'));
  d.setDate(day+1);
 }
}
function snapshot(s){
 const data=JSON.parse(s.trim().replace(/^```(?:json)?\s*|\s*```$/g,''));
 if(!/^\d{4}-(0[1-9]|1[0-2])$/.test(data.month)||!Array.isArray(data.events)||typeof data.notice!=='string'||data.notice.length>500)throw Error();
 const events=data.events.map(({d,t,s})=>{
  if(typeof d!=='string'||d.slice(0,7)!==data.month||!/^\d{4}-\d\d-\d\d$/.test(d)||new Date(d).toISOString().slice(0,10)!==d||
   typeof t!=='string'||!/^$|^([01]\d|2[0-3]):[0-5]\d$/.test(t)||typeof s!=='string'||s.length>150)throw Error();
  return {d,t,s};
 });
 if(JSON.stringify(events).length>24000)throw Error();
 delete state.months[data.month];state.months[data.month]=events;
 while(Object.keys(state.months).length>3)delete state.months[Object.keys(state.months)[0]];
 controls();calendar();save();note('予定更新 '+new Date().toLocaleString('ja-JP'));
}
function refresh(k=key(month())){note('MUSE に予定を照会中…');post('refresh',k);}
function appliance(device,arg){
 note(device+' 受付確認中…');post('device',device,{arg});
}
const modes=['自動','冷房','除湿','送風','暖房'];
function ac(mode,value){appliance('エアコン',value+','+(modes.indexOf(mode)+1)+',1,on');}
function handle(input,explicit){
 let q=input.normalize('NFKC').trim().replace(/[。！!]+$/,'');
 const wake=/^(モガドール|モバドール|もがどーる|モガちゃん|もがちゃん|チャッピー)[、,\s]*/;
 const called=wake.test(q);
 q=q.replace(wake,'');
 const simple=q.replace(/\s/g,'');
 const power=simple.match(/^(ライト2|ライト|電気|扇風機|エアコン)(?:を|の電源を)?(つけて|付けて|点けて|入れて|オン|消して|けして|切って|オフ)(?:ください|ね)?$/);
 const climate=simple.match(/^エアコン(?:を|の)?(暖房|冷房|除湿|送風|自動)(?:で|を)?(?:(\d{2})度)?(?:にして|に設定)?$/);
 if(!explicit&&!state.conv&&!called&&!power&&!climate&&Date.now()>wakeUntil)return;
 wakeUntil=0;
 if(!q){if(called){wakeUntil=Date.now()+15000;say('呼んだぁ、指揮官？');}return;}
 if(!explicit&&last===simple&&Date.now()-sent<15000)return;
 if(q.length>500)return note('500文字以内で入力してください');
 last=simple;sent=Date.now();
 if(power)return appliance(power[1]==='電気'?'ライト':power[1],/消|けし|切|オフ/.test(power[2])?'turnOff':'turnOn');
 if(climate)return ac(climate[1],climate[2]||(climate[1]==='暖房'?24:26));
 const alarmText=simple.replace(/^アラームを?(.+?)(?:にセット|に設定)?$/,'$1アラーム');
 const a=alarmText.match(/^(?:午前)?(\d{1,2})(?:時|:)(\d{1,2})?分?(?:に|の)?(?:アラーム(?:を設定)?|起こして)$/);
 if(a&&+a[1]<24&&+(a[2]||0)<60)return post('alarm',pad(a[1])+':'+pad(a[2]||0));
 const context=state.history.filter(h=>h.who===label()||h.who==='指揮官→'+label()).slice(-6).map(h=>h.who+' '+h.t).join('\n');
 log('指揮官→'+label(),q);thinking=Date.now()+90000;
 $('msg').textContent=label()+' に送信中…　'+q;
 post('ask',q,{actor:state.actor,context});
}
function clearBuffer(){clearTimeout(timer);pending='';manual=false;}
function heard(t){
 if(!visible||voice==='speaking'||(!manual&&!always))return;
 const norm=s=>s.replace(/[\s、。？！「」]/g,'');
 if(norm(t).length>=12&&norm(spoken).includes(norm(t).slice(0,12)))return;
 pending+=t;clearTimeout(timer);
 timer=setTimeout(()=>{const text=pending,once=manual;clearBuffer();if(visible)handle(text,once);},manual?0:1400);
}

function spontaneous(text){
 const d=new Date(),m=d.getHours()*60+d.getMinutes();
 if(state.quiet!==false&&(m>=1320||m<390)){$('msg').textContent=text;log('モガドール',text);}
 else say(text,'モガドール');
}
function inbox(raw){
 const x=JSON.parse(raw);
 if(typeof x.id!=='string'||!x.id||x.id.length>96||(state.seen.includes(x.id)||Object.prototype.hasOwnProperty.call(state.seenUntil||{},x.id))||!Number.isFinite(x.expires)||x.expires<Date.now()||x.expires>Date.now()+86400000)return;
 state.seenUntil=Object.fromEntries(Object.entries(state.seenUntil||{}).filter(([,expiry])=>expiry>Date.now()));
 Object.defineProperty(state.seenUntil,x.id,{value:x.expires,enumerable:true,configurable:true,writable:true});save();
 if(x.type==='STATE_UPDATE'||x.type==='CALENDAR_UPDATE')snapshot(JSON.stringify(x.value));
 if(typeof x.value!=='string'||x.value.length>500)return;
 if(x.type==='MESSAGE'){$('msg').textContent=x.value;log('モガドール',x.value);}
 if(x.type==='SPEAK'&&visible)spontaneous(x.value);
 if(x.type==='ALARM_SET'&&visible&&confirmAction('時計で確認　'+x.value,x.expires))post('alarm',x.value);
 if(x.type==='DEVICE_COMMAND'&&visible&&typeof x.arg==='string'&&confirmAction('家電操作　'+x.value+' '+x.arg,x.expires))appliance(x.value,x.arg);
}
function confirmAction(t,expires){return visible&&Date.now()<expires&&window.confirm(t)&&visible&&Date.now()<expires;}
function receive(type,v){
 switch(type){
 case 'restore':
  Object.assign(state,JSON.parse(v));controls();calendar();
  if(state.history.length)$('msg').textContent=state.history[state.history.length-1].t;
  break;
 case 'terminal':$('terminal').checked=v==='true';break;
 case 'visible':visible=v==='yes';if(!visible)clearBuffer();else tick();break;
 case 'voice':voice=v;controls();break;
 case 'repeat':always=v==='on';controls();break;
 case 'heard':heard(v);break;
 case 'error':thinking=0;note(v);if($('msg').textContent.includes('送信中…'))$('msg').textContent=v;break;
 case 'reply_muse':case 'reply_chatgpt':
  thinking=0;say(Array.from(v.trim()).slice(0,120).join('')||'空の回答です',type==='reply_muse'?'モガドール':'チャッピー');break;
 case 'speech_result':if(v.trim()&&v.trim()!=='NO_SPEECH')spontaneous(v.trim().slice(0,500));break;
 case 'notice_result':state.notice=v.slice(0,8000);controls();save();if($('carddialog').open&&$('cardtitle').textContent==='お知らせ')$('cardfull').textContent=state.notice;note('お知らせ更新 '+new Date().toLocaleString('ja-JP'));break;
 case 'snapshot':try{snapshot(v)}catch{note('予定の形式を確認できません。前回の表示を保持します');}break;
 case 'inbox':try{inbox(v)}catch{note('端末用メッセージの形式を確認してください');}break;
 case 'weather':case 'laundry':$(type).textContent=v;break;
 case 'device':note(v);say(v);break;
 case 'movie':parts=[];replaceMedia('video','default.mp4');break;
 case 'chunk':parts.push(v);break;
 case 'play':replaceMedia('video','data:video/mp4;base64,'+parts.join(''));parts=[];break;
 }
}
function replaceMedia(kind,src){
 const el=document.createElement(kind);el.id='mog';el.autoplay=el.muted=el.loop=el.playsInline=true;
 if(kind==='video')el.onerror=()=>replaceMedia('img','portrait.jpg');
 el.src=src;$('mog').replaceWith(el);bindPortrait();
}
function bindPortrait(){
 $('mog').onclick=()=>{
  const el=$('mog');el.classList.remove('hop');void el.offsetWidth;el.classList.add('hop');
  for(let i=0;i<6;i++)setTimeout(sparkle,90*i);
  $('msg').textContent='呼んだぁ、指揮官？　モガドールはここだよぉ。';
  if(!document.fullscreenElement)document.documentElement.requestFullscreen?.().catch(()=>{});
 };
}
function sparkle(){
 const el=document.createElement('div'),r=$('mog').getBoundingClientRect();
 el.className='spark';el.textContent=Math.random()<.5?'✦':'♡';
 el.style.cssText='left:'+(r.left+Math.random()*r.width)+'px;top:'+(r.top+.8*r.height)+'px;animation-duration:4s';
 document.body.append(el);setTimeout(()=>el.remove(),4200);
}
function tick(){
 const d=new Date(),h=d.getHours()+d.getMinutes()/60;
 $('clock').textContent=pad(d.getHours())+':'+pad(d.getMinutes());
 $('date').textContent=d.toLocaleDateString('ja-JP',{month:'long',day:'numeric',weekday:'short'});
 $('dim').style.opacity=h>=22||h<6.5?'.72':'0';
 const busy=thinking>Date.now();
 $('status').textContent=voice==='speaking'?'● 話してるよぉ':busy?'● 考えてるよぉ…':voice==='listening'?'● 音声認識中':always?'● 常時待受中':'● 待機中';
 $('mog').classList.toggle('speaking',voice==='speaking');$('mog').classList.toggle('thinking',busy&&voice!=='speaking');
 if(visible&&state.noticePrompt&&Number(state.noticeInterval)>0&&Date.now()-(state.noticeLast||0)>=Number(state.noticeInterval)*60000)requestNotice();
 if(visible&&state.speechPrompt&&Number(state.speechInterval)>0&&Date.now()-(state.speechLast||0)>=Number(state.speechInterval)*60000)requestSpeech();
 const jst=new Date(Date.now()+32400000).toISOString(),today=jst.slice(0,10);
 if(visible&&state.morning&&jst.slice(11,13)>='07'&&state.day!==today){
  state.day=today;save();refresh(today.slice(0,7));
 }
}
function move(n){monthOffset=n?monthOffset+n:0;calendar();}
function adjust(n){temp=Math.min(30,Math.max(16,temp+n));$('actemp').textContent=temp+'℃';}
const actions=[()=>$('sbpanel').style.display='block',historyPanel,()=>refresh(),()=>move(-1),()=>move(0),()=>move(1),historyPanel,
 ()=>$('sbpanel').style.display='none',
 ...['ライト','ライト2','扇風機'].flatMap(d=>[()=>appliance(d,'turnOn'),()=>appliance(d,'turnOff')]),
 ()=>ac('暖房',temp),()=>ac('冷房',temp),()=>appliance('エアコン','turnOff'),()=>adjust(-1),()=>adjust(1)];
document.querySelectorAll('[data-action]').forEach(el=>el.onclick=actions[+el.dataset.action]);
function stop(){clearBuffer();always=false;post('stop');controls();}
$('mic').onclick=()=>{if(always||voice!=='idle')stop();else{manual=true;post('start');}};
$('always').onclick=()=>{if(always)stop();else{clearBuffer();always=true;post('repeat');controls();}};
$('convmode').onclick=()=>{clearBuffer();state.conv=!state.conv;save();controls();};
$('actor').onclick=()=>{stop();state.actor=state.actor==='muse'?'chatgpt':'muse';save();controls();};
$('entry').onsubmit=e=>{e.preventDefault();handle($('prompt').value,true);$('prompt').value='';};
$('options').onclick=()=>{$('speechprompt').value=state.speechPrompt||'';$('speechinterval').value=String(state.speechInterval||0);$('prefs').showModal();};
function saveSpeech(){state.speechPrompt=$('speechprompt').value.trim();state.speechInterval=Number($('speechinterval').value);state.speechLast=Date.now();save();}
function requestSpeech(){if(!state.speechPrompt)return note('定期発話の指示を設定してください');state.speechLast=Date.now();save();post('periodicSpeech',state.speechPrompt);}
$('speechsave').onclick=saveSpeech;
$('speechnow').onclick=()=>{saveSpeech();requestSpeech();};
$('done').onclick=()=>$('prefs').close();
$('terminal').onchange=e=>post('terminal',String(e.target.checked));
$('quiet').onchange=e=>{state.quiet=e.target.checked;save();};
$('morning').onchange=e=>{state.morning=e.target.checked;save();};
$('alarm').onclick=()=>$('time').showModal();
$('set').onclick=()=>{post('alarm',$('at').value);$('time').close();};
$('cancel').onclick=()=>$('time').close();
for(const [id,cmd] of Object.entries({exit:'back',mail:'inbox',setup:'settings',auth:'nexus',choose:'video',reset:'resetVideo'}))$(id).onclick=()=>post(cmd);
function requestNotice(){if(!state.noticePrompt)return note('お知らせの指示を設定してください');state.noticeLast=Date.now();save();post('notice',state.noticePrompt);note('お知らせをMUSEに照会中…');}
for(const [id,title] of [['weather','天気'],['laundry','洗濯'],['notice','お知らせ']]){$(id).parentElement.onclick=()=>{$('cardtitle').textContent=title;$('cardfull').textContent=$(id).textContent;$('noticeconfig').hidden=id!=='notice';$('weatherrefresh').hidden=id!=='weather';$('noticeprompt').value=state.noticePrompt||'';$('noticeinterval').value=String(state.noticeInterval||0);$('carddialog').showModal();};}
$('cardclose').onclick=()=>$('carddialog').close();
$('weatherrefresh').onclick=()=>post('weather');
function saveNotice(){state.noticePrompt=$('noticeprompt').value.trim();state.noticeInterval=Number($('noticeinterval').value);state.noticeLast=Date.now();save();}
$('noticesave').onclick=()=>{saveNotice();$('carddialog').close();};
$('noticenow').onclick=()=>{saveNotice();requestNotice();};
replaceMedia('video','default.mp4');setInterval(tick,500);setInterval(()=>{if(visible)sparkle();},2500);post('ready');
