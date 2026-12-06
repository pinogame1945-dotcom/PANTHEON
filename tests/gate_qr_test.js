const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const java=fs.readFileSync('app/src/main/java/com/pantheon/personal/GateActivity.java','utf8');
const script=java.match(/QR_SCRIPT = """([\s\S]*?)""";/)[1];
function fixture({origin='https://mypage.fitplace.jp',path='/',modal=false,partial=false,dialog=false,disabled=false,button=true,hidden=false}={}){
  let clicks=0,style=null;
  const marker='data-pantheon-qr-focus';
  function el(rect={left:0,top:0,right:400,bottom:600,width:400,height:600}){
    const attrs=new Map();
    return {isConnected:true, getClientRects:()=>[rect],getBoundingClientRect:()=>rect,
      getAttribute:k=>attrs.get(k)||null,setAttribute:(k,v)=>attrs.set(k,v),
      removeAttribute:k=>attrs.delete(k),hasAttribute:k=>attrs.has(k)};
  }
  const qr=el({left:100,top:100,right:300,bottom:300,width:200,height:200});
  const m=el(partial?{left:20,top:20,right:380,bottom:580,width:360,height:560}:undefined);
  m.querySelector=s=>s==='.qr-container > img'?qr:null;
  const d=el(),b=el();b.disabled=disabled;b.click=()=>clicks++;
  const doc={
    querySelectorAll(s){if(s==='['+marker+']')return m.hasAttribute(marker)?[m]:[];
      if(s==='.m_modal')return modal?[m]:[];
      if(s==='.m_modal,[role="dialog"]')return dialog?[d]:(modal?[m]:[]);
      throw Error('unexpected query '+s);},
    querySelector(s){assert.equal(s,'button[data-testid="footer-button-qr"]');return button?b:null;},
    getElementById(){return style;},
    createElement(tag){assert.equal(tag,'style');return {remove(){style=null;}};},
    head:{appendChild(s){style=s;}}
  };
  const run=action=>vm.runInNewContext(script+'('+JSON.stringify(action)+')',{
    location:{origin,pathname:path},document:doc,innerWidth:400,innerHeight:600,
    getComputedStyle:e=>({visibility:hidden&&e===b?'hidden':'visible',display:'block',opacity:'1'})
  });
  return {run,clicks:()=>clicks,styled:()=>!!style,marked:()=>m.hasAttribute(marker)};
}
let f=fixture();assert.equal(f.run('open'),'clicked');assert.equal(f.clicks(),1);
assert.equal(f.run('inspect'),'waiting');assert.equal(f.clicks(),1);
for(const opts of [{disabled:true},{hidden:true},{button:false}]){
  f=fixture(opts);assert.equal(f.run('open'),'waiting');assert.equal(f.clicks(),0);
}
f=fixture({dialog:true});assert.equal(f.run('open'),'blocked');assert.equal(f.clicks(),0);
f=fixture({modal:true});assert.equal(f.run('open'),'visible');assert.equal(f.clicks(),0);
assert.equal(f.styled(),true);assert.equal(f.marked(),true);
assert.equal(f.run('inspect'),'visible');assert.equal(f.run('restore'),'restored');
assert.equal(f.styled(),false);assert.equal(f.marked(),false);
f=fixture({modal:true,partial:true});assert.equal(f.run('open'),'visible');assert.equal(f.styled(),false);
for(const opts of [{origin:'https://example.com'},{path:'/login'}]){
  f=fixture(opts);assert.equal(f.run('open'),'outside');assert.equal(f.clicks(),0);
}
console.log('GATE QR fixture tests PASS');
