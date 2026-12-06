const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const java = fs.readFileSync('app/src/main/java/com/pantheon/personal/GateActivity.java','utf8');
const probe = java.match(/private static final String QR_PROBE = """([\s\S]*?)""";/)[1];
const cleanup = java.match(/private static final String QR_CLEANUP = "(.*?)";/)[1];
function fixture({origin='https://mypage.fitplace.jp',button=true,disabled=false,qr=false,other=false,full=true}={}){
  let clicks=0,styles=0;const classes=new Set();let style;
  const rect={left:0,top:0,right:full?411:300,bottom:642,width:full?411:300,height:642};
  const element={isConnected:true,getClientRects:()=>[rect],getBoundingClientRect:()=>rect};
  const img={...element};
  const modal={...element,querySelectorAll:()=>qr?[img]:[],classList:{add:x=>classes.add(x),remove:x=>classes.delete(x)}};
  const control={...element,disabled,getAttribute:()=>null,click:()=>clicks++};
  const doc={querySelectorAll(q){
    if(q==='.m_modal')return [...(qr?[modal]:[]),...(other?[{...element,querySelectorAll:()=>[]}]:[])];
    if(q==='.pantheon-qr-focus')return classes.has('pantheon-qr-focus')?[modal]:[];
    if(q==='button[data-testid="footer-button-qr"]')return button?[control]:[];
    throw Error(q);
  },getElementById:()=>style,createElement:()=>({remove(){style=undefined;}}),head:{appendChild(s){style=s;styles++;}}};
  const ctx=vm.createContext({location:{origin},document:doc,innerWidth:411,innerHeight:642,getComputedStyle:()=>({visibility:'visible',display:'block'})});
  return {run:allow=>vm.runInContext(probe+'('+allow+')',ctx),clean:()=>vm.runInContext(cleanup,ctx),clicks:()=>clicks,styles:()=>styles,focused:()=>classes.has('pantheon-qr-focus')};
}
let f=fixture();assert.equal(f.run(true),'clicked');assert.equal(f.run(false),'waiting');assert.equal(f.clicks(),1);
f=fixture({button:false});assert.equal(f.run(true),'waiting');assert.equal(f.clicks(),0);
f=fixture({disabled:true});assert.equal(f.run(true),'waiting');assert.equal(f.clicks(),0);
f=fixture({origin:'https://example.com'});assert.equal(f.run(true),'foreign');assert.equal(f.clicks(),0);
f=fixture({other:true});assert.equal(f.run(true),'modal');assert.equal(f.clicks(),0);
f=fixture({qr:true});assert.equal(f.run(true),'qr');assert.equal(f.clicks(),0);assert.equal(f.focused(),true);assert.equal(f.run(false),'qr');assert.equal(f.styles(),1);f.clean();assert.equal(f.focused(),false);
f=fixture({qr:true,other:true});assert.equal(f.run(true),'modal');assert.equal(f.styles(),0);
f=fixture({qr:true,full:false});assert.equal(f.run(true),'layout');assert.equal(f.styles(),1);
console.log('GATE QR DOM fixture tests PASS');
