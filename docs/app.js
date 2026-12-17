'use strict';
const $=s=>document.querySelector(s), esc=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const paths={back:'m15 5-7 7 7 7M8 12h13',play:'m9 5 11 7-11 7Z',pause:'M8 5v14M16 5v14',next:'m5 5 11 7-11 7ZM19 5v14',prev:'m19 5-11 7 11 7ZM5 5v14',close:'m6 6 12 12M18 6 6 18',plus:'M12 5v14M5 12h14',search:'M21 21l-6-6M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0',voice:'M4 10v4M8 6v12M12 3v18M16 6v12M20 10v4',settings:'M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8ZM12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2',bookmark:'M6 3h12v18l-6-4-6 4Z',style:'M3 5h14M10 5v15M15 12h7M18.5 12v8',list:'M8 5h13M8 12h13M8 19h13M3 5h.1M3 12h.1M3 19h.1',sleep:'M20 15a9 9 0 0 1-11-11A9 9 0 1 0 20 15Z',learn:'m2 8 10-5 10 5-10 5ZM6 11v7c4 3 8 3 12 0v-7M22 8v9',edit:'m4 16 12-12 4 4L8 20H4ZM14 6l4 4',trash:'M3 6h18M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7M14 10v7',more:'M12 5h.1M12 12h.1M12 19h.1',arrow:'M4 12h16m-6-6 6 6-6 6',chevron:'m9 6 6 6-6 6',download:'M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5',note:'M8 6h12M8 12h12M8 18h8M3 6h.1M3 12h.1M3 18h.1',headphones:'M4 14v-3a8 8 0 0 1 16 0v3M4 12h3v8H4ZM17 12h3v8h-3Z',restore:'M3 5v6h6M3 11a9 9 0 1 1 2 8',rewind:'m10 5-6 5 6 5M4 10h10a6 6 0 0 1 0 12',forward:'m14 5 6 5-6 5M20 10h-10a6 6 0 0 0 0 12'};
const icon=n=>`<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${paths[n]||paths.note}"/></svg>`;
const ib=(n,label,action,extra='')=>`<button class="icon" aria-label="${esc(label)}" data-action="${action}" ${extra}>${icon(n)}</button>`;
const samples=[{id:'ferry',title:'The Night Ferry',author:'An original Folio story',format:'STORY',chapters:[{title:'The landing',sentences:['At nine each evening a little ferry crossed the river with every light on.','Mina could tell the hour from her bedroom wall.','The windows of the boat painted seven gold squares across the plaster, and the squares slid slowly over her map of the world.','On the first night of summer, there were eight.','The extra light was blue. It stopped on the tiny island she had drawn in the middle of the ocean.','She put on her shoes and ran down to the landing.','The air beside the river was cool, and the lamps along the path flickered in the breeze.','A heron stood among the reeds, waiting so quietly that Mina almost walked past it.','The ferry drew nearer.','She could hear the soft slap of water against the wooden hull.','For a moment she forgot why she had come, and listened to the sound of the river.','Then the ferryman looked up and raised his lantern.']},{title:'A crossing',sentences:['An old man in a green coat was untying the last rope.','“Have you room for one more?” she called.','He handed her a small brass lamp. Behind its blue glass, a moth was asleep.','“Hold it high,” he said. “We have a new stop tonight.”','The river opened like a book. Somewhere beyond the last row of houses, a shore of white sand began to shine.']},{title:'The new shore',sentences:['Mina stepped onto a beach that smelled of rain.','Every shell on the sand held a different sound.','She lifted one to her ear and heard the bell of a bicycle, far away.','“We collect the things people forget to listen to,” the ferryman said.','Mina sat down with the lamp beside her. For once, she had nowhere else to be.']}]},{id:'attention',title:'The Art of Paying Attention',author:'Folio reading notes',format:'ESSAY',chapters:[{title:'Start small',sentences:['A moment of attention can change the shape of a day.','Notice the warmth of a cup, the space between two sounds, or the colour of a familiar doorway.','You do not need to record everything. Begin by noticing one thing fully.']},{title:'Make room',sentences:['Read a page slowly. Give its sentences time to settle.','When the mind wanders, return to the words without rushing.','Attention grows through this small, patient return.']}]}];
const defaults={book:'ferry',chapter:0,sentence:0,positions:{},progressByBook:{},marks:[],rules:[],settings:{dark:true,sepia:false,sans:true,font:17,spacing:145,scroll:true,highlight:true,rate:100,pitch:100,pause:0,learn:false,reps:2,gap:1,wait:5,voice:'',language:''},excluded:{},timer:0,books:samples};
let state;try{state={...structuredClone(defaults),...JSON.parse(localStorage.getItem('folio-preview-v1')||'{}')};state.settings={...defaults.settings,...state.settings};if(!Array.isArray(state.books)||!state.books.length)state.books=structuredClone(samples)}catch{state=structuredClone(defaults)}
const readingPages=['cover','contents','reader','sleep','learn'];
let renderedPage='',renderedBook='',renderedChapter=-1;
let folderFiles=[];
let previousPage='library';
let page='library',playing=false,voices=[],speechToken=0,turn=0,waitUntil=0,continueWait=null,query='',sort='recent';
const save=()=>{try{localStorage.setItem('folio-preview-v1',JSON.stringify(state))}catch{toast('Browser storage is unavailable. Changes last for this visit.')}};
const book=()=>state.books.find(b=>b.id===state.book)||state.books[0];
const chapter=()=>book().chapters[state.chapter]||book().chapters[0];
const percent=()=>bookProgress(book());
function safePosition(){state.book=book().id;state.chapter=Math.max(0,Math.min(state.chapter,book().chapters.length-1));state.sentence=Math.max(0,Math.min(state.sentence,chapter().sentences.length-1))}safePosition();
const clock=s=>`${Math.floor(s/60).toString().padStart(2,'0')}:${(s%60).toString().padStart(2,'0')}`;
const remaining=()=>Math.max(0,Math.ceil((state.timer-Date.now())/1000));
const disabled=()=>state.excluded[state.book]||[];
const progress=p=>`<div class="progress"><span style="width:${p}%"></span></div>`;
function cover(b,small=false){return `<div class="cover ${b.id==='attention'?'rose':''} ${small?'small':''}" aria-hidden="true"><div class="cover-title">${esc(b.title)}</div><div class="cover-author">FOLIO ORIGINALS</div></div>`}
function toast(text){$('#toast').textContent=text;$('#toast').classList.add('visible');clearTimeout(toast.timeout);toast.timeout=setTimeout(()=>$('#toast').classList.remove('visible'),3500)}
function nav(next) {
    if (page !== next) previousPage=page;
    page=next;
    query='';
    render();
}
// Record progress separately for each chapter, including when the reader jumps.
function progressForBook(b) {
    if (!state.progressByBook || typeof state.progressByBook !== 'object') state.progressByBook = {};
    if (!Object.hasOwn(state.progressByBook,b.id) || !state.progressByBook[b.id] || typeof state.progressByBook[b.id] !== 'object') {
        const saved = b.id === state.book ? state : state.positions[b.id];
        const omitted = state.excluded[b.id] || [];
        // Recover the reached position for older preview saves.
        state.progressByBook[b.id] = Object.fromEntries(b.chapters.map((chapter,i) => [
            i, saved && i < saved.chapter && !omitted.includes(i) ? chapter.sentences.length :
                saved && i === saved.chapter ? saved.sentence : 0
        ]));
    }
    return state.progressByBook[b.id];
}
function chapterReadCount(b,index) {
    const value = Number(progressForBook(b)?.[index]);
    return Number.isFinite(value) ? Math.max(0,Math.min(b.chapters[index].sentences.length,Math.floor(value))) : 0;
}
function recordProgress(count=state.sentence) {
    const progress = progressForBook(book());
    progress[state.chapter] = Math.max(chapterReadCount(book(),state.chapter), Math.min(chapter().sentences.length,count));
}
function rememberPosition(){
    recordProgress();
    state.positions[state.book]={chapter:state.chapter,sentence:state.sentence};
    save();
}
function openBook(id){stop();progressForBook(book());progressForBook(state.books.find(b=>b.id===id));state.book=id;const pos=state.positions[id]||{chapter:0,sentence:0};Object.assign(state,pos);safePosition();rememberPosition();nav('reader')}
function header() {
    if (page === 'library') {
        return `<header class="toolbar"><span class="logo" aria-hidden="true">▂▆█▅</span><h2>Library</h2>
          ${ib('download','Import from folder','scan-folder')}${ib('voice','Narration','nav:voice')}${ib('settings','Settings','nav:settings')}</header>`;
    }
    const titles = {voice:'Narration', marks:'Bookmarks', rules:'Pronunciation', settings:'Settings', appearance:'Reading style', notification:'Media controls'};
    if (readingPages.includes(page)) {
        return `<header class="toolbar reading-toolbar">${ib('back','Back to library','nav:library')}<h2>${esc(book().title)}</h2>
          ${ib('voice','Narration','nav:voice')}${ib('bookmark','Add bookmark','bookmark')}${ib('style','Reading style','nav:appearance')}${ib('more','More reader options','reader-menu')}</header>`;
    }
    return `<header class="toolbar">${ib('back','Back','back')}<h2>${esc(titles[page])}</h2>
       ${ib('list','Library','nav:library')}</header>`;
}
function readingTabs() {
    const labels = {cover:'Cover',contents:'Contents',reader:'Read',sleep:'Sleep',learn:'Learn'};
    return `<nav class="reading-tabs" aria-label="Reading pages">${readingPages.map(key =>
        `<button class="${page===key?'selected':''}" aria-pressed="${page===key}" data-action="nav:${key}">${labels[key]}</button>`).join('')}</nav>`;
}
function mini() {
    return `<div class="mini-player"><button class="mini-info" data-action="nav:reader"><b>${esc(book().title)}</b><small>${esc(chapter().title)}</small></button>${ib(playing?'pause':'play',playing?'Pause':'Play','toggle')}${ib('next','Next sentence','next')}</div>`;
}
function bookProgress(b) {
    const count = b.chapters.reduce((sum,c)=>sum+c.sentences.length,0);
    const read = b.chapters.reduce((sum,_,i)=>sum+chapterReadCount(b,i),0);
    return Math.floor(100*read/Math.max(count,1));
}
function library() {
    let books=state.books.filter(b=>(b.title+' '+b.author).toLowerCase().includes(query.toLowerCase()));
    if(sort==='title') books.sort((a,b)=>a.title.localeCompare(b.title));
    if(sort==='author') books.sort((a,b)=>a.author.localeCompare(b.author));
    return `<div class="content library-content">
        <div class="library-top"><div><h1>Your books</h1><p>${state.books.length} in library</p></div>
          <button class="button compact" data-action="add">${icon('plus')} Add</button></div>
        <label class="search">${icon('search')}<input id="library-search" type="search" placeholder="Search books and authors" aria-label="Search library" value="${esc(query)}"></label>
        <div class="section-row"><span>${books.length} books</span><select id="sort" aria-label="Sort library">
          ${[['recent','Recent'],['title','Title'],['author','Author']].map(([value,label])=>`<option value="${value}" ${sort===value?'selected':''}>${label}</option>`).join('')}</select></div>
        <div id="books">${books.map(b=>{
          const active=b.id===state.book;
          const pct=bookProgress(b);
          return `<article class="book-row ${active?'active-book':''}">
            <button class="book-cover-button" aria-label="Read ${esc(b.title)}" data-action="open:${b.id}">${cover(b,true)}</button>
            <div class="book-info"><button class="book-title" data-action="open:${b.id}"><b>${esc(b.title)}</b></button>
              <small>${esc(b.author)} · ${esc(b.format)}</small>
              <div class="book-status">${active?'Current book · ':''}${pct}% read</div>
              <div class="book-actions"><button class="text-button" data-action="open:${b.id}">${pct?'Resume':'Read'}</button><button class="text-button" data-action="listen:${b.id}">${icon('play')} Listen</button></div></div>
            ${ib('more','Details for '+b.title,'book:'+b.id)}
            ${progress(pct)}
          </article>`;
        }).join('')||'<p class="muted">No books match your search.</p>'}</div>
        <button class="scan-row" data-action="scan-folder">${icon('download')} Scan a folder ${icon('chevron')}</button>
      </div>`;
}
function reader() {
    const lines=chapter().sentences;
    const paragraphs=[];
    for(let i=0;i<lines.length;i+=3) {
        paragraphs.push(`<p class="reading-paragraph">${lines.slice(i,i+3).map((text,j)=>{
            const n=i+j,active=n===state.sentence;
            return `<span role="button" tabindex="0" class="sentence ${active&&state.settings.highlight?'current':''}" data-action="sentence:${n}" aria-current="${active?'true':'false'}" aria-label="Read sentence ${n+1}">${esc(text)}</span>`;
        }).join(' ')}</p>`);
    }
    return `<div class="subnav">${ib('prev','Previous chapter','chapter-prev',state.chapter===0?'disabled':'')}<button class="chapter-title" data-action="nav:contents">${state.chapter+1}. ${esc(chapter().title)}</button>${ib('next','Next chapter','chapter-next',state.chapter===book().chapters.length-1?'disabled':'')}</div>
      ${waitUntil?'<button class="continue-practice" data-action="continue">Your turn · Continue</button>':''}<div class="content reader" id="reader-text"><h1 class="chapter-heading">${esc(chapter().title)}</h1>
       ${paragraphs.join('')}<button class="text-button next-chapter" data-action="${state.chapter<book().chapters.length-1?'chapter-next':'nav:library'}">${state.chapter<book().chapters.length-1?'Next chapter →':'Back to library →'}</button></div>`;
}
function floatingPlayer() {
    return `<section class="floating-player" aria-label="Narration controls">
        ${ib(playing?'pause':'play',playing?'Pause':'Play','toggle',
          'data-testid="main-play" aria-pressed="'+playing+'"')}
        </section>`;
}

function coverPage() {
    return `<div class="content cover-page"><div class="large-cover">${cover(book())}</div>
       <h1>${esc(book().title)}</h1><p class="muted">${esc(book().author)}</p>
       <p class="cover-progress">${book().chapters.length} chapters · ${percent()}% complete</p>
       ${progress(percent())}<button class="button" data-action="nav:reader">Continue reading ${icon('arrow')}</button></div>`;
}
function contents() {
    const b=book();
    const complete=b.chapters.filter((c,i)=>chapterReadCount(b,i)===c.sentences.length).length;
    return `<div class="content contents-content"><div class="contents-head">${cover(b,true)}
      <div><h3>${esc(b.title)}</h3><p>${esc(b.author)}</p>
      <small class="total-progress">${percent()}% of book read · ${complete} of ${b.chapters.length} chapters complete</small>
      ${progress(percent())}</div></div>
      <div class="contents-label"><span>Chapters</span><span>Include in audio</span></div>
      ${b.chapters.map((c,i)=>{
        const read=chapterReadCount(b,i), percentage=Math.floor(read*100/c.sentences.length);
        const current=i===state.chapter;
        return `<div class="chapter-row ${current?'active':''}" data-chapter-index="${i}">
          <span>${String(i+1).padStart(2,'0')}</span><button data-action="chapter:${i}" aria-current="${current?'true':'false'}">
            ${current?'<small class="current-label">Currently reading</small>':''}<b>${esc(c.title)}</b>
            <small class="chapter-progress-text">${percentage}% read${read===c.sentences.length?' · Completed':''}</small>
            <span class="chapter-progress-track" role="progressbar" aria-label="${esc(c.title)} progress" aria-valuemin="0" aria-valuemax="100" aria-valuenow="${percentage}"><span style="width:${percentage}%"></span></span>
          </button>
          <input type="checkbox" aria-label="Include ${esc(c.title)}" data-exclude="${i}" ${disabled().includes(i)?'':'checked'}></div>`;
      }).join('')}</div>`;
}

const range=(label,key,min,max,unit)=>`<label class="range-row" for="${key}"><span>${label}</span><output data-value="${key}">${state.settings[key]}${unit}</output></label><input type="range" id="${key}" data-setting="${key}" data-unit="${unit}" min="${min}" max="${max}" value="${state.settings[key]}">`;
const toggle=(label,key)=>`<label class="switch-row"><span>${label}</span><input type="checkbox" role="switch" data-setting="${key}" ${state.settings[key]?'checked':''}></label>`;
const link=(name,label,next)=>`<button class="nav-row" data-action="nav:${next}">${icon(name)}<span>${label}</span>${icon('chevron')}</button>`;
function localVoiceChoices() {
    return voices.filter(v=>!state.settings.language||v.lang===state.settings.language);
}
function voice() {
    const languages=[...new Set(voices.map(v=>v.lang))].sort();
    return `<div class="content settings-content">
      <div class="section-heading">Voice</div>
      <div class="preference-line"><div><b>Speech engine</b><small>System speech · browser preview</small></div>${icon('headphones')}</div>
      <div class="select-box preference-line"><div><label for="language">Language</label><select id="language" data-setting="language"><option value="">Automatic</option>${languages.map(lang=>`<option value="${esc(lang)}" ${lang===state.settings.language?'selected':''}>${esc(lang)}</option>`).join('')}</select></div></div>
      <div class="select-box preference-line"><div><label for="voice">Offline voice</label><select id="voice" data-setting="voice"><option value="">Automatic local voice</option>${localVoiceChoices().map(v=>`<option value="${esc(v.voiceURI)}" ${v.voiceURI===state.settings.voice?'selected':''}>${esc(v.name)} · ${esc(v.lang)}</option>`).join('')}</select></div></div>
      ${!voices.length?'<p class="muted">No local voices reported by this browser.</p>':''}
      <div class="section-heading">Delivery</div>
      ${range('Speech speed','rate',40,250,'%')}${range('Pitch','pitch',50,200,'%')}${range('Pause after sentence','pause',0,2000,' ms')}
      <div class="section-heading">Try the voice</div>
      <label class="settings-label" for="preview-text">Preview text</label><textarea class="field" id="preview-text">A quiet evening is a good time for a story.</textarea>
      <div class="row preview-buttons"><button class="button" data-action="preview">${icon('play')} Preview voice</button><button class="text-button" data-action="stop">Stop</button></div>
      ${link('edit','Pronunciation','rules')}${link('learn','Learn mode','learn')}
      <p class="notice">Installed Android speech engines and voice data are available in the APK.</p></div>`;
}
function appearance(){return `<div class="content"><div class="sample-style">A light shone across the river.</div>${range('Text size','font',14,34,' px')}${range('Line spacing','spacing',120,220,'%')}${toggle('Sans serif type','sans')}${toggle('Warm paper','sepia')}${toggle('Dark theme','dark')}${toggle('Follow narration','scroll')}${toggle('Highlight sentence','highlight')}</div>`}
function marks(){return `<div class="content"><div class="section-row"><span class="eyebrow">SAVED PASSAGES</span><button class="text-button" data-action="bookmark">Add current sentence</button></div>${state.marks.length?state.marks.map((m,i)=>`<div class="mark-row"><button data-action="mark-open:${i}"><b>${esc(m.note)}</b><small>${esc(state.books.find(b=>b.id===m.book)?.title||'Book')} · Chapter ${m.chapter+1}</small></button>${ib('edit','Edit bookmark','mark-edit:'+i)}${ib('trash','Delete bookmark','mark-delete:'+i)}</div>`).join(''):`<div class="empty">${icon('bookmark')}<p>Keep a sentence close.</p><p class="muted">Use the bookmark icon in the reader to save a passage.</p></div>`}</div>`}
function rules(){return `<div class="content"><p class="muted">Change what is spoken while keeping the original words on the page.</p><button class="button" data-action="rule-new">${icon('plus')} New rule</button>${state.rules.map((r,i)=>`<div class="rule-detail"><div class="row"><b>${esc(r.pattern)}</b><span style="flex:1"></span>${ib('edit','Edit rule','rule-edit:'+i)}${ib('trash','Delete rule','rule-delete:'+i)}</div><p>${r.silence?'Skip matching sentence':'→ '+esc(r.replacement||'Silence matching text')}</p><label class="switch-row"><span>Enabled${r.regex?' · Regex':''}</span><input type="checkbox" role="switch" data-rule="${i}" ${r.enabled?'checked':''}></label></div>`).join('')}</div>`}
function sleep() {
    return `<div class="content sleep-content"><h1>Sleep timer</h1><p class="muted">Stop narration after</p>
      <div class="timer-picker"><button class="icon timer-step" data-action="timer-adjust:-5" aria-label="Five fewer minutes">−</button>
        <div class="minute-field"><input id="custom-minutes" aria-label="Custom minutes" type="number" min="1" max="1440" value="${state.sleepMinutes||15}"><span>minutes</span></div>
        <button class="icon timer-step" data-action="timer-adjust:5" aria-label="Five more minutes">+</button></div>
      <div class="timer-grid">${[15,30,45,60,90].map(n=>`<button data-action="timer:${n}">${n} min</button>`).join('')}<button data-action="timer:0">Off</button></div>
      <button class="button timer-start" data-action="timer-custom">Start timer</button>
      <div class="timer-status"><span>${icon('sleep')} Time remaining</span><strong data-countdown>${remaining()?clock(remaining()):'Off'}</strong><button class="text-button" data-action="timer:0">Turn off</button></div>
      <p class="muted">The timer continues during pauses.</p></div>`;
}
function learn() {
    return `<div class="content settings-content"><div class="section-heading">Practice</div>${toggle('Learn mode','learn')}
      <p class="muted">Repeat each sentence, then leave time to say it aloud. Use Continue to finish the wait early.</p>
      ${range('Repetitions','reps',1,8,'')}${range('Between repetitions','gap',0,10,' sec')}${range('Your turn','wait',0,30,' sec')}
      <button class="button" style="margin-top:20px" data-action="nav:reader">Back to reading ${icon('arrow')}</button></div>`;
}
function settings(){return `<div class="content">${toggle('Dark theme','dark')}${link('style','Reading style','appearance')}${link('bookmark','Bookmarks','marks')}${link('voice','Narration','voice')}${link('edit','Pronunciation','rules')}${link('learn','Learn mode','learn')}${link('sleep','Sleep timer','sleep')}${link('headphones','Media controls preview','notification')}<div class="eyebrow" style="margin-top:16px">YOUR DATA</div><button class="nav-row" data-action="export">${icon('download')}<span>Export preview backup</span>${icon('chevron')}</button><button class="nav-row" data-action="restore">${icon('restore')}<span>Restore preview backup</span>${icon('chevron')}</button><p class="notice">Preview backups contain your browser library, including text you add here. Android metadata backups exclude imported book contents. No preview data is sent to a server.</p><button class="text-button danger" data-action="reset">Reset this preview</button></div>`}
function notification(){return `<div class="content"><div class="eyebrow">ANDROID MEDIA CONTROLS</div><p class="muted">A visual demonstration of the app’s media session. Buttons below control the preview.</p><div class="notification"><small>▂▆█ · Folio Voice</small><h3>${esc(book().title)}</h3><p>${esc(chapter().title)}</p><div class="controls">${ib('prev','Previous sentence','prev')}${ib(playing?'pause':'play',playing?'Pause':'Play','toggle')}${ib('next','Next sentence','next')}</div></div><p class="notice">A web page cannot create the Android app’s notification, acquire its audio focus or test lock-screen, headset and Bluetooth controls. These must be checked with the APK on a phone.</p><button class="button subtle" data-action="nav:reader">Open reader</button></div>`}
function style(){const d=$('.device');d.classList.toggle('dark',state.settings.dark);$('#dialog').classList.toggle('dark',state.settings.dark);d.classList.toggle('sepia',state.settings.sepia);d.classList.toggle('sans',state.settings.sans);d.style.setProperty('--font',state.settings.font+'px');d.style.setProperty('--spacing',state.settings.spacing/100)}
function render() {
    safePosition();
    style();
    const scroller=$('.content');
    const samePage=page===renderedPage && state.book===renderedBook;
    const chapterChanged=state.chapter!==renderedChapter;
    const oldScroll=samePage?(scroller?.scrollTop||0):0;
    const views={library,reader,cover:coverPage,contents,voice,appearance,marks,rules,sleep,learn,settings,notification};
    const main=$('#app'),reading=readingPages.includes(page);
    main.dataset.page=page;
    main.innerHTML=header()+(reading?readingTabs():'')+views[page]()+ (reading?floatingPlayer():mini());
    const playButton=$('[data-testid="main-play"]');
    if(playButton){playButton.classList.add('play');playButton.classList.toggle('is-playing',playing);}
    const nextScroller=$('.content');
    if(nextScroller) nextScroller.scrollTop=oldScroll;
    if(page==='reader'&&state.settings.scroll) {
        $('.sentence[aria-current="true"]')?.scrollIntoView({block:'nearest',behavior:'auto'});
    } else if(page==='contents'&&(!samePage||chapterChanged)) {
        $('.chapter-row.active')?.scrollIntoView({block:'nearest',behavior:'auto'});
    }
    renderedPage=page;
    renderedBook=state.book;
    renderedChapter=state.chapter;
}
function modal(title,body,buttons){const d=$('#dialog');d.innerHTML=`<h2 id="dialog-title">${title}</h2>${body}<div class="row"><button class="text-button" data-action="dialog-close">Cancel</button>${buttons}</div>`;if(!d.open)d.showModal()}
const formButton=(text,action)=>`<button class="button" data-action="${action}">${text}</button>`;
function bookmarkDialog(index=-1){const m=state.marks[index];modal(m?'Edit bookmark':'Save this passage',`<p class="muted">${esc(chapter().sentences[state.sentence])}</p><label for="mark-note">Note</label><input id="mark-note" class="field" maxlength="500" value="${esc(m?.note||chapter().sentences[state.sentence].slice(0,60))}">`,formButton('Save','mark-save:'+index))}
function ruleDialog(i=-1){const r=state.rules[i]||{pattern:'',replacement:'',whole:true,sensitive:false,regex:false,silence:false};modal(i<0?'New pronunciation':'Edit pronunciation',`<label for="rule-pattern">Word, phrase or regex</label><input class="field" id="rule-pattern" maxlength="200" value="${esc(r.pattern)}"><label for="rule-replace">Speak instead (blank silences the match)</label><input class="field" id="rule-replace" maxlength="500" value="${esc(r.replacement)}">${['whole','sensitive','regex','silence'].map((key,n)=>`<label class="switch-row"><span>${['Whole words','Case sensitive','Regular expression','Skip matching sentence'][n]}</span><input id="rule-${key}" type="checkbox" ${r[key]?'checked':''}></label>`).join('')}<label for="rule-test">Test sentence</label><input class="field" id="rule-test" value="Mina crossed the river."><p class="muted" id="rule-result" aria-live="polite"></p>`,`<button class="text-button" data-action="rule-test">Test text</button>`+formButton('Save rule','rule-save:'+i))}
function draftRule(){return {pattern:$('#rule-pattern').value,replacement:$('#rule-replace').value,whole:$('#rule-whole').checked,sensitive:$('#rule-sensitive').checked,regex:$('#rule-regex').checked,silence:$('#rule-silence').checked,enabled:true}}
function pattern(r){if(!r.pattern.trim())throw Error('Enter a word or pattern.');if(r.pattern.length>200||/\([^)]*[+*][^)]*\)[+*{]/.test(r.pattern))throw Error('Simplify this pattern for the browser preview.');if(r.regex)new RegExp(r.pattern,'u');let p=r.regex?r.pattern:r.pattern.replace(/[.*+?^${}()|[\]\\]/g,'\\$&');if(r.whole)p=`(?<![\\p{L}\\p{N}_])(?:${p})(?![\\p{L}\\p{N}_])`;return new RegExp(p,r.sensitive?'gu':'giu')}
function pronounce(text,rules=state.rules){for(const r of rules){if(!r.enabled)continue;const re=pattern(r);if(r.silence&&re.test(text))return '';text=text.replace(re,()=>r.replacement);if(text.length>12000)throw Error('Pronunciation result is too long.')}return text}
function stop(){speechToken++;playing=false;turn=0;waitUntil=0;if(continueWait){continueWait();continueWait=null}window.speechSynthesis?.cancel()}
const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
async function say(text,token){return new Promise((resolve,reject)=>{if(token!==speechToken)return resolve();const u=new SpeechSynthesisUtterance(text);u.rate=state.settings.rate/100;u.pitch=state.settings.pitch/100;u.voice=localVoiceChoices().find(v=>v.voiceURI===state.settings.voice)||localVoiceChoices()[0]||voices[0];u.onend=resolve;u.onerror=e=>e.error==='canceled'||e.error==='interrupted'?resolve():reject(Error('The browser could not play this voice.'));window.speechSynthesis.speak(u)})}
function nextPosition(direction=1){let c=state.chapter,s=state.sentence+direction;while(c>=0&&c<book().chapters.length){if(disabled().includes(c)){c+=direction;s=direction>0?0:(book().chapters[c]?.sentences.length||1)-1;continue}if(s>=book().chapters[c].sentences.length){c++;s=0;continue}if(s<0){c--;s=(book().chapters[c]?.sentences.length||1)-1;continue}return {chapter:c,sentence:s}}return null}
async function start(){progressForBook(book());if(!window.speechSynthesis||!voices.length){toast('No local browser voice is available. Try narration in the Android APK.');return}stop();if(disabled().includes(state.chapter)){const c=book().chapters.findIndex((_,i)=>i>=state.chapter&&!disabled().includes(i));if(c<0){toast('Include a chapter in Contents first.');return}state.chapter=c;state.sentence=0}const token=++speechToken;playing=true;try{while(playing&&token===speechToken){const text=pronounce(chapter().sentences[state.sentence]);const count=state.settings.learn?state.settings.reps:1;for(turn=0;turn<count;turn++){if(token!==speechToken)return;render();if(text)await say(text,token);if(token!==speechToken)return;if(turn<count-1)await delay(state.settings.gap*1000)}if(state.settings.learn&&state.settings.wait>0&&text){waitUntil=Date.now()+state.settings.wait*1000;render();await Promise.race([delay(state.settings.wait*1000),new Promise(r=>continueWait=r)]);continueWait=null;waitUntil=0}if(token!==speechToken)return;recordProgress(state.sentence+1);save();await delay(state.settings.pause);if(token!==speechToken)return;const next=nextPosition();if(!next){stop();rememberPosition();toast('You’ve finished this book.');render();return}Object.assign(state,next);rememberPosition()}}catch(e){if(token===speechToken){stop();toast(e.message);render()}}}
async function preview(){if(!voices.length){toast('No local browser voice is available.');return}stop();const token=++speechToken;try{await say(pronounce($('#preview-text').value.slice(0,2000)),token)}catch(e){toast(e.message)}}
function jump(c,s=0,resume=playing){progressForBook(book());stop();state.chapter=c;state.sentence=s;safePosition();rememberPosition();render();if(resume)start()}
function setTimer(minutes){if(!Number.isInteger(minutes)||minutes<0||minutes>1440){toast('Choose between 1 and 1440 minutes.');return}if(minutes)state.sleepMinutes=minutes;state.timer=minutes?Date.now()+minutes*60000:0;save();render();toast(minutes?`Sleep timer set for ${minutes} minutes.`:'Sleep timer off.')}
function downloadBackup(){const a=document.createElement('a');const url=URL.createObjectURL(new Blob([JSON.stringify({folioPreview:1,state},null,2)],{type:'application/json'}));a.href=url;a.download='folio-preview-backup.json';a.click();setTimeout(()=>URL.revokeObjectURL(url),2000);toast('Preview backup exported.')}
function validBackup(o){if(o?.folioPreview!==1||!o.state||!Array.isArray(o.state.books)||!o.state.books.length||o.state.books.length>100)throw Error('This is not a supported preview backup.');for(const b of o.state.books){if(typeof b.id!=='string'||typeof b.title!=='string'||!Array.isArray(b.chapters)||!b.chapters.length)throw Error('Invalid book data.');for(const c of b.chapters)if(typeof c.title!=='string'||!Array.isArray(c.sentences)||!c.sentences.length||c.sentences.some(x=>typeof x!=='string'))throw Error('Invalid chapter data.')}if(!Array.isArray(o.state.rules)||!Array.isArray(o.state.marks))throw Error('Invalid reading data.');o.state.rules.forEach(pattern);const s={...defaults.settings,...o.state.settings};for(const [k,min,max] of [['rate',40,250],['pitch',50,200],['font',14,34],['spacing',120,220],['pause',0,2000],['reps',1,8],['gap',0,10],['wait',0,30]])if(!Number.isInteger(s[k])||s[k]<min||s[k]>max)throw Error('Invalid setting.');return {...structuredClone(defaults),...o.state,settings:s,timer:0}}
async function fileInput(restore=false){const input=document.createElement('input');input.type='file';input.accept=restore?'.json':'.txt,text/plain';input.onchange=async()=>{try{const f=input.files[0];if(!f)return;if(f.size>2000000)throw Error('Choose a file smaller than 2 MB for the preview.');const text=await f.text();if(restore){const next=validBackup(JSON.parse(text));stop();state=next;safePosition();save();nav('library');toast('Preview restored.')}else{addText(f.name.replace(/\.txt$/i,''),text)}}catch(e){toast(e.message)}};input.click()}
function textBook(title,text) {
    if(!text.trim()) throw Error('Add some text first.');
    if(text.length>200000) throw Error('Use up to 200,000 characters per book in this preview.');
    const parts=text.trim().split(/(?<=[.!?।])\s+|\n+/u).filter(Boolean);
    return {id:'text-'+Date.now()+'-'+Math.random().toString(36).slice(2,9),
        title:title.trim()||'Quick read',author:'Added by you',format:'TXT',chapters:[{title:'Your text',sentences:parts}]};
}
function addText(title,text) {
    try {
        const added=textBook(title,text);
        state.books.push(added);
        $('#dialog').close();
        openBook(added.id);
        toast('Text added to your library.');
    } catch(error) {toast(error.message);}
}
function selectFolder() {
    const input=document.createElement('input');
    input.type='file';
    input.webkitdirectory=true;
    input.multiple=true;
    input.onchange=()=>{
        folderFiles=Array.from(input.files).filter(file=>/\.txt$/i.test(file.name)&&file.size<=200000);
        if(!folderFiles.length){toast('No supported TXT files in this folder. For EPUBs, use Android.');return;}
        const rows=folderFiles.map((file,i)=>`<label class="folder-choice"><input type="checkbox" data-folder-index="${i}"><span>${esc(file.name)}<small>${esc(file.webkitRelativePath||file.name)}</small></span></label>`).join('');
        modal('Choose books from folder',`<p class="muted">${folderFiles.length} TXT files found. Select the books to add.</p>
          <div class="folder-selection">${rows}</div><button class="text-button" data-action="folder-select-all">Select all</button><span class="folder-count" aria-live="polite">0 selected</span>`,
          '<button class="button" data-action="folder-import" disabled>Import selected</button>');
    };
    input.click();
}
function refreshFolderCount() {
    const count=document.querySelectorAll('[data-folder-index]:checked').length;
    const label=$('.folder-count'),button=$('[data-action="folder-import"]');
    if(label)label.textContent=count+' selected';
    if(button)button.disabled=count===0;
}
async function importFolder() {
    const selected=Array.from(document.querySelectorAll('[data-folder-index]:checked')).map(el=>folderFiles[Number(el.dataset.folderIndex)]);
    if(!selected.length)return;
    if(selected.length+state.books.length>100){toast('Choose fewer books for the preview (100 maximum).');return;}
    if(selected.reduce((n,file)=>n+file.size,0)>1000000){toast('Choose up to 1 MB of text at a time.');return;}
    try {
        const books=[];
        for(const file of selected) books.push(textBook(file.name.replace(/\.txt$/i,''),await file.text()));
        state.books.push(...books);
        folderFiles=[];
        save();
        $('#dialog').close();
        nav('library');
        toast(books.length+' books added to your library.');
    } catch(error) {toast(error.message);}
}

async function action(cmd){const [name,arg]=cmd.split(':');const n=Number(arg);switch(name){case'nav':nav(arg);break;case'back':nav(previousPage);break;case'open':openBook(arg);break;case'listen':openBook(arg);start();break;case'dialog-close':$('#dialog').close();break;case'scan-folder':modal('Scan a folder','<p class="muted">Choose a folder, then select the books to import. This prototype scans TXT files. Android scans EPUB and other supported formats.</p>',formButton('Choose folder','folder-picker'));break;case'folder-picker':$('#dialog').close();selectFolder();break;case'folder-select-all':document.querySelectorAll('[data-folder-index]').forEach(el=>el.checked=true);refreshFolderCount();break;case'folder-import':await importFolder();break;case'add':modal('Add book','<p class="muted">Try pasted text or a TXT file here. EPUB, PDF, Word and other formats are handled by the Android app.</p><label for="book-title">Title</label><input class="field" id="book-title" value="Quick read"><label for="book-text">Text to read</label><textarea class="field" id="book-text" placeholder="Paste a passage…"></textarea>','<button class="text-button" data-action="import-txt">Choose TXT</button>'+formButton('Add text','add-text'));break;case'add-text':addText($('#book-title').value,$('#book-text').value);break;case'import-txt':$('#dialog').close();fileInput();break;case'book':{const b=state.books.find(x=>x.id===arg);modal(esc(b.title),`<p class="muted">${esc(b.author)}<br>${b.chapters.length} chapters · ${esc(b.format)}</p>`,formButton('Read','book-read:'+b.id)+`<button class="text-button danger" data-action="remove:${b.id}">Remove book</button>`);break}case'book-read':$('#dialog').close();openBook(arg);break;case'remove':if(state.books.length===1){toast('Keep at least one book in the preview.');break}stop();state.books=state.books.filter(b=>b.id!==arg);delete state.progressByBook[arg];delete state.positions[arg];state.marks=state.marks.filter(m=>m.book!==arg);safePosition();save();$('#dialog').close();render();break;case'toggle':if(playing){stop();render()}else{start();render()}break;case'stop':stop();render();break;case'preview':preview();break;case'sentence':jump(state.chapter,n);break;case'next':case'prev':{if($('#dialog').open)$('#dialog').close();const p=nextPosition(name==='next'?1:-1);if(p)jump(p.chapter,p.sentence);break}case'rewind':case'forward':{if($('#dialog').open)$('#dialog').close();const resume=playing;stop();for(let i=0;i<5;i++){const p=nextPosition(name==='forward'?1:-1);if(p)Object.assign(state,p)}rememberPosition();render();if(resume)start();break}case'chapter-next':case'chapter-prev':{const i=state.chapter+(name==='chapter-next'?1:-1);if(i>=0&&i<book().chapters.length)jump(i);break}case'chapter':jump(n,0,false);nav('reader');break;case'bookmark':bookmarkDialog();break;case'mark-edit':bookmarkDialog(n);break;case'mark-save':{const note=$('#mark-note').value.trim();if(!note){toast('Add a note.');break}const mark={book:state.book,chapter:state.chapter,sentence:state.sentence,note};if(n<0)state.marks.push(mark);else state.marks[n]={...state.marks[n],note};save();$('#dialog').close();render();toast('Bookmark saved.');break}case'mark-delete':state.marks.splice(n,1);save();render();break;case'mark-open':{const m=state.marks[n];openBook(m.book);jump(m.chapter,m.sentence,false);break}case'rule-new':ruleDialog();break;case'rule-edit':ruleDialog(n);break;case'rule-save':case'rule-test':try{const r=draftRule();pattern(r);if(name==='rule-test'){$('#rule-result').textContent=pronounce($('#rule-test').value,[r])||'This sentence is silenced.';break}if(n<0)state.rules.push(r);else state.rules[n]=r;save();$('#dialog').close();render();toast('Pronunciation rule saved.')}catch(e){toast(e.message)}break;case'rule-delete':state.rules.splice(n,1);save();render();break;case'timer':setTimer(n);break;case'timer-adjust':{const field=$('#custom-minutes');field.value=Math.max(1,Math.min(1440,(Number(field.value)||15)+n));state.sleepMinutes=Number(field.value);save();break}case'timer-custom':setTimer(Number($('#custom-minutes').value));break;case'continue':continueWait?.();waitUntil=0;render();break;case'reader-menu':modal('Reading tools',`<div class='row seek-options'>${ib('prev','Previous sentence','prev')}${ib('rewind','Rewind about 30 seconds','rewind')}${ib('forward','Forward about 30 seconds','forward')}${ib('next','Next sentence','next')}</div><div>${link('bookmark','Bookmarks','marks')}${link('edit','Pronunciation','rules')}${link('learn','Learn mode','learn')}${link('headphones','Media controls preview','notification')}</div>`,formButton('Stop narration','stop-close'));break;case'stop-close':stop();$('#dialog').close();render();break;case'export':downloadBackup();break;case'restore':fileInput(true);break;case'reset':modal('Reset preview?','<p class="muted">This removes books and changes saved by this preview in this browser.</p>',formButton('Reset preview','reset-confirm'));break;case'reset-confirm':stop();state=structuredClone(defaults);save();$('#dialog').close();nav('library');toast('Preview reset.');break}}
document.addEventListener('click',e=>{const button=e.target.closest('[data-action]');if(!button||button.disabled)return;const cmd=button.dataset.action;if(cmd.startsWith('nav:')&&$('#dialog').open)$('#dialog').close();action(cmd)});
document.addEventListener('change',e=>{const el=e.target;if(el.dataset.folderIndex!==undefined)refreshFolderCount();if(el.dataset.setting){const key=el.dataset.setting;state.settings[key]=el.type==='checkbox'?el.checked:el.type==='range'?Number(el.value):el.value;if(key==='language')state.settings.voice='';save();style();if(!['font','spacing','rate','pitch','pause','reps','gap','wait'].includes(key))render()}if(el.dataset.exclude!==undefined){const i=Number(el.dataset.exclude);const excluded=new Set(disabled());el.checked?excluded.delete(i):excluded.add(i);state.excluded[state.book]=[...excluded];save();if(playing&&i===state.chapter&&!el.checked){const next=nextPosition();if(next)jump(next.chapter,next.sentence);else{stop();render()}}}if(el.dataset.rule!==undefined){state.rules[Number(el.dataset.rule)].enabled=el.checked;save()}if(el.id==='sort'){sort=el.value;render()}});
document.addEventListener('input',e=>{const el=e.target;if(el.dataset.setting&&el.type==='range'){const key=el.dataset.setting;state.settings[key]=Number(el.value);const out=$(`[data-value="${key}"]`);if(out)out.textContent=el.value+el.dataset.unit;style()}if(el.id==='library-search'){const cursor=el.selectionStart;query=el.value;render();const next=$('#library-search');next.focus();try{next.setSelectionRange(cursor,cursor)}catch{}}});
document.addEventListener('contextmenu',e=>{const sentence=e.target.closest('.sentence');if(sentence){e.preventDefault();jump(state.chapter,Number(sentence.dataset.action.split(':')[1]),false);bookmarkDialog()}});
document.addEventListener('keydown',e=>{
    if(e.target.matches('.sentence')&&(e.key==='Enter'||e.key===' ')){e.preventDefault();action(e.target.dataset.action)}
});
let swipeStart=null;
$('#app').addEventListener('touchstart',e=>{
    if(readingPages.includes(page)&&!e.target.closest('button,input,select,textarea,[data-testid]')) {
        const t=e.changedTouches[0];swipeStart={x:t.clientX,y:t.clientY};
    } else swipeStart=null;
},{passive:true});
$('#app').addEventListener('touchend',e=>{
    if(!swipeStart)return;
    const t=e.changedTouches[0],dx=t.clientX-swipeStart.x,dy=t.clientY-swipeStart.y;
    swipeStart=null;
    if(Math.abs(dx)>70&&Math.abs(dx)>Math.abs(dy)*1.6){
        const destination=readingPages[readingPages.indexOf(page)+(dx<0?1:-1)];
        if(destination)nav(destination);
    }
},{passive:true});
document.querySelectorAll('[data-preview-page]').forEach(button=>button.addEventListener('click',()=>nav(button.dataset.previewPage)));
$('#reset-preview').onclick=()=>action('reset');
function loadVoices(){voices=(window.speechSynthesis?.getVoices()||[]).filter(v=>v.localService);if(page==='voice')render()}if(window.speechSynthesis){window.speechSynthesis.onvoiceschanged=loadVoices;loadVoices()}
setInterval(()=>{if(state.timer&&remaining()===0){state.timer=0;stop();save();render();toast('Sleep timer finished. Narration stopped.')}document.querySelectorAll('[data-countdown]').forEach(x=>x.textContent=remaining()?clock(remaining()):'Off');document.querySelectorAll('[data-timer-label]').forEach(x=>x.textContent=remaining()?clock(remaining()):'Sleep')},500);
window.addEventListener('beforeunload',()=>{rememberPosition();window.speechSynthesis?.cancel()});
const requestedScreen=new URLSearchParams(location.search).get('screen');
if([...readingPages,'library','voice','settings'].includes(requestedScreen))page=requestedScreen;
render();
