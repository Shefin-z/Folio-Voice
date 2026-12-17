/* Browser interaction tests. Speech is a deterministic test double, not audible synthesis. */
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const http=require('node:http');
const fs=require('node:fs');
const path=require('node:path');
const root=path.resolve(__dirname,'../docs');
const output=path.resolve(__dirname,'../.tools/prototype-tests');fs.mkdirSync(output,{recursive:true});
const results=[];
const server=http.createServer((req,res)=>{const file=path.join(root,req.url.split('?')[0]==='/'?'index.html':req.url.split('?')[0]);if(!file.startsWith(root+path.sep)){res.writeHead(403).end();return}fs.readFile(file,(err,data)=>{if(err){res.writeHead(404).end();return}res.setHeader('Content-Type',file.endsWith('.css')?'text/css':file.endsWith('.js')?'text/javascript':'text/html');res.end(data)})});
(async()=>{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const executable=process.env.CHROME_PATH||(process.platform==='win32'?'C:/Program Files/Google/Chrome/Application/chrome.exe':undefined);
 const browser=await chromium.launch({headless:true,...(executable?{executablePath:executable}:{})});
 try{
 const p=await browser.newPage({viewport:{width:1440,height:1030},acceptDownloads:true});const errors=[];p.on('pageerror',e=>errors.push(e.message));
 await p.addInitScript(()=>{
  window.__spoken=[];window.__cancelled=0;window.__speechDelay=10;
  window.SpeechSynthesisUtterance=class{constructor(text){this.text=text}};
  Object.defineProperty(window,'speechSynthesis',{value:{getVoices:()=>[{name:'Local test',voiceURI:'local-test',lang:'en-US',localService:true},{name:'Network test',voiceURI:'remote',lang:'en-US',localService:false}],cancel(){window.__cancelled++},speak(u){window.__spoken.push({text:u.text,rate:u.rate,pitch:u.pitch});setTimeout(()=>u.onend?.(),window.__speechDelay)}}});
 });
 await p.clock.install();
 await p.goto(`http://127.0.0.1:${server.address().port}/`);
 const action=async cmd=>{
  let target=p.locator(`[data-action="${cmd}"]:visible`).first();
  if(['next','prev'].includes(cmd)&&await target.count()===0){await p.locator('[data-action="reader-menu"]').click();target=p.locator(`[data-action="${cmd}"]:visible`).first();}
  if(cmd.startsWith('nav:')&&await target.count()===0){
   const back=p.locator('[data-action="nav:library"]').first();if(await back.count())await back.click();
   if(cmd==='nav:reader'){await p.locator('[data-action="open:ferry"]').first().click();return}
   target=p.locator(`[data-action="${cmd}"]:visible`).first();
   if(await target.count()===0)await p.locator('[data-action="nav:settings"]').first().click();
  }
  await target.click();
 };
 const check=async(name,fn)=>{await fn();results.push({name,result:'passed'});console.log('PASS',name)};
 await check('Library search and sorting',async()=>{await p.getByRole('searchbox').fill('attention');assert.equal(await p.locator('.book-row').count(),1);await p.getByRole('searchbox').fill('');await p.getByLabel('Sort library').selectOption('title');assert.equal(await p.locator('.book-row').count(),2)});
 await p.screenshot({path:path.join(output,'desktop.png'),fullPage:true});
 await check('Reader, sentence navigation and chapters',async()=>{await action('open:ferry');await action('sentence:2');await action('next');assert.equal(await p.locator('[aria-current=true]').getAttribute('data-action'),'sentence:3');await action('prev');await action('nav:contents');assert.match(await p.locator('.chapter-row.active .chapter-progress-text').innerText(),/25% read/);
 await p.getByLabel('Include A crossing').uncheck();await action('chapter:2');assert.match(await p.locator('.chapter-title').innerText(),/new shore/);await action('nav:contents');assert.match(await p.locator('[data-chapter-index="1"] .chapter-progress-text').innerText(),/^0% read/);await action('chapter:0')});
 await check('Bookmarks create, edit and jump',async()=>{await action('bookmark');await p.locator('#mark-note').fill('A saved moment');await action('mark-save:-1');await action('nav:marks');assert.match(await p.locator('.mark-row').innerText(),/saved moment/);await action('mark-edit:0');await p.locator('#mark-note').fill('Changed note');await action('mark-save:0');await action('mark-open:0');assert.equal(await p.locator('.sentence.current').count(),1)});
 await check('Appearance and persistent settings',async()=>{await action('nav:appearance');await p.locator('[data-setting=dark]').check();await p.locator('[data-setting=sepia]').check();await p.locator('[data-setting=font]').fill('26');await p.locator('[data-setting=font]').dispatchEvent('change');assert(await p.locator('.device').evaluate(el=>el.classList.contains('dark')));await p.reload();await action('nav:appearance');assert.equal(await p.locator('[data-setting=font]').inputValue(),'26');await p.locator('[data-setting=dark]').uncheck();await p.locator('[data-setting=sepia]').uncheck()});
 await check('Pronunciation matching, validation and persistence',async()=>{await action('nav:rules');await action('rule-new');await p.locator('#rule-pattern').fill('Mina');await p.locator('#rule-replace').fill('Meena');await action('rule-test');assert.match(await p.locator('#rule-result').innerText(),/Meena/);await action('rule-save:-1');await action('rule-new');await p.locator('#rule-pattern').fill('[');await p.locator('#rule-regex').check();await action('rule-save:-1');assert(await p.locator('#dialog').evaluate(el=>el.open));await action('dialog-close');await p.reload();await action('nav:rules');assert.equal(await p.locator('.rule-detail').count(),1)});
 await check('Dynamic local voice list and preview settings',async()=>{await action('nav:voice');assert.equal(await p.locator('#voice option').count(),2);await p.locator('#voice').selectOption('local-test');await p.locator('#rate').fill('130');await p.locator('#rate').dispatchEvent('change');await p.locator('#pitch').fill('90');await p.locator('#pitch').dispatchEvent('change');await p.locator('#preview-text').fill('Mina reads.');await action('preview');await p.waitForTimeout(30);const spoken=await p.evaluate(()=>window.__spoken.at(-1));assert.equal(spoken.text,'Meena reads.');assert.equal(spoken.rate,1.3);assert.equal(spoken.pitch,.9)});
 await check('Learn mode repeats and manual continuation',async()=>{await action('nav:learn');await p.locator('[data-setting=learn]').check();await p.locator('#gap').fill('0');await p.locator('#gap').dispatchEvent('change');await p.locator('#wait').fill('30');await p.locator('#wait').dispatchEvent('change');await p.evaluate(()=>window.__spoken=[]);await action('nav:reader');await action('sentence:0');await action('toggle');await p.locator('[data-action=continue]').waitFor();assert.equal(await p.evaluate(()=>window.__spoken.length),2);await action('continue');await p.waitForTimeout(500);assert(await p.evaluate(()=>window.__spoken.length>=4));await action('toggle');await action('nav:learn');await p.locator('[data-setting=learn]').uncheck()});
 await check('Sleep timer presets, validation and expiry',async()=>{await action('nav:sleep');await action('timer:15');assert.match(await p.locator('.timer-status [data-countdown]').innerText(),/1[45]:/);await p.locator('#custom-minutes').fill('-1');await action('timer-custom');assert.match(await p.locator('#toast').innerText(),/between/);await p.locator('#custom-minutes').fill('1');await action('timer-custom');await p.clock.fastForward(61000);assert.equal(await p.locator('.timer-status [data-countdown]').innerText(),'Off');await p.clock.resume()});
 await check('TXT import, escaped content and backup round trip',async()=>{await action('nav:library');await action('add');await p.locator('#book-title').fill('My notes');await p.locator('#book-text').fill('A new sentence. <img src=x onerror=alert(1)>');await action('add-text');assert.equal(await p.locator('.sentence').count(),2);assert.equal(await p.locator('.reader img').count(),0);await action('nav:settings');const dlPromise=p.waitForEvent('download');await action('export');const dl=await dlPromise;const file=await dl.path();assert.equal(JSON.parse(fs.readFileSync(file,'utf8')).folioPreview,1);await action('reset');await action('reset-confirm');assert.equal(await p.locator('.book-row').count(),2);await action('nav:settings');const chooser=p.waitForEvent('filechooser');await action('restore');await(await chooser).setFiles(file);await p.locator('.book-row').filter({hasText:'My notes'}).waitFor();assert.equal(await p.locator('.book-row').count(),3)});
 await check('Mobile layout and media controls',async()=>{await p.setViewportSize({width:390,height:844});await action('open:ferry');await p.screenshot({path:path.join(output,'mobile-reader.png')});assert(await p.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth));await action('nav:notification');await action('next');await p.screenshot({path:path.join(output,'mobile-media.png')});assert.match(await p.locator('.notification').innerText(),/Folio Voice/) });
 await check('File picker import and book removal',async()=>{
  await action('nav:library');await action('add');const choose=p.waitForEvent('filechooser');await action('import-txt');
  await(await choose).setFiles({name:'Local sample.txt',mimeType:'text/plain',buffer:Buffer.from('A local file. One more sentence.')});
  await p.locator('.sentence').first().waitFor();assert.match(await p.locator('.toolbar h2').innerText(),/Local sample/);
  await action('nav:library');const row=p.locator('.book-row').filter({hasText:'Local sample'});await row.getByRole('button',{name:'Details for Local sample'}).click();
  await p.locator('[data-action^="remove:"]').click();assert.equal(await p.locator('.book-row').filter({hasText:'Local sample'}).count(),0);
 });
 await check('Bookmark and rule deletion',async()=>{await action('nav:marks');await action('mark-delete:0');assert.equal(await p.locator('.mark-row').count(),0);await action('nav:rules');await action('rule-delete:0');assert.equal(await p.locator('.rule-detail').count(),0)});
 await check('All preview screens and narrow responsive layout',async()=>{
  for(const screen of ['library','reader','contents','voice','appearance','marks','rules','sleep','learn','settings','notification']){await action('nav:'+screen);assert(await p.locator('#app').isVisible())}
  for(const width of [320,390,768,1440]){await p.setViewportSize({width,height:900});assert(await p.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth))}
 });
 await check('Reading tabs, current chapter and floating play button',async()=>{
  await p.setViewportSize({width:390,height:844});
  await action('nav:library');await action('open:ferry');await action('nav:cover');
  assert.match(await p.locator('.cover-page').innerText(),/The Night Ferry/);
  await action('nav:contents');await action('chapter:2');await action('nav:contents');
  assert.match(await p.locator('.chapter-row.active').innerText(),/Currently reading.*The new shore/s);
  await action('nav:reader');await p.locator('#app').evaluate(el=>{
   const target=el.querySelector('.reader');
   for(const [type,x] of [['touchstart',280],['touchend',60]]){
    target.dispatchEvent(new TouchEvent(type,{bubbles:true,changedTouches:[new Touch({identifier:1,target,clientX:x,clientY:210})]}))
   }
  });
  assert.equal(await p.locator('#app').getAttribute('data-page'),'sleep');
  const minutes=Number(await p.locator('#custom-minutes').inputValue());await action('timer-adjust:5');assert.equal(await p.locator('#custom-minutes').inputValue(),String(minutes+5));
  await action('nav:reader');
  assert.equal(await p.locator('.floating-player button').count(),1);
  assert.equal(await p.locator('.player-row,.compact-player,.player-info').count(),0);
  assert.equal(await p.locator('.floating-player').evaluate(e=>getComputedStyle(e).position),'absolute');
  await p.evaluate(()=>window.__speechDelay=3000);
  await action('toggle');
  await p.locator('.floating-player .is-playing').waitFor();await p.waitForTimeout(160);
  assert.equal(await p.locator('.floating-player button').getAttribute('aria-label'),'Pause');
  assert(Number(await p.locator('.floating-player button').evaluate(e=>getComputedStyle(e).opacity))<0.6);
  await action('toggle');
  assert.equal(await p.locator('.floating-player button').getAttribute('aria-label'),'Play');
  await p.evaluate(()=>window.__speechDelay=10);
  await p.locator('#app [data-action="nav:voice"]').first().click();await action('back');
  assert.equal(await p.locator('#app').getAttribute('data-page'),'reader');
 });
 await check('Folder scan preview imports only checked TXT documents',async()=>{
  const dir=fs.mkdtempSync(path.join(output,'folder-fixture-'));
  fs.writeFileSync(path.join(dir,'Selected book.txt'),'A selected book. Its second sentence.');
  fs.writeFileSync(path.join(dir,'Unselected book.txt'),'A book to leave out.');
  try{
   await action('nav:library');await action('scan-folder');
   const chosen=p.waitForEvent('filechooser');await action('folder-picker');await(await chosen).setFiles(dir);
   await p.locator('.folder-choice').filter({hasText:/^Selected book.txt/}).waitFor();
   assert(await p.locator('[data-action=folder-import]').isDisabled());
   await p.locator('.folder-choice').filter({hasText:/^Selected book.txt/}).locator('input').check();
   await action('folder-import');
   await p.locator('.book-row').filter({hasText:'Selected book'}).waitFor();
   assert.equal(await p.locator('.book-row').filter({hasText:'Selected book'}).count(),1);
   assert.equal(await p.locator('.book-row').filter({hasText:'Unselected book'}).count(),0);
  }finally{for(const name of fs.readdirSync(dir))fs.unlinkSync(path.join(dir,name));fs.rmdirSync(dir)}
 });
 await check('Completed chapter reaches 100 percent',async()=>{
   await action('nav:library');await action('add');
   await p.locator('#book-title').fill('Progress check');
   await p.locator('#book-text').fill('First sentence. Last sentence.');
   await action('add-text');await action('toggle');
   await p.getByRole('button',{name:'Play',exact:true}).waitFor();
   await action('nav:contents');
   assert.match(await p.locator('.chapter-progress-text').innerText(),/100% read · Completed/);
   assert.match(await p.locator('.total-progress').innerText(),/100% of book read/);
 });
 await check('No uncaught browser errors',async()=>assert.deepEqual(errors,[]));
 fs.writeFileSync(path.join(output,'results.json'),JSON.stringify({tests:results.length,failures:0,results},null,2));
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1}).finally(()=>server.close());
