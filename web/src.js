import './style.css';
import {zipSync, unzipSync, strToU8, strFromU8} from 'fflate';
import translations from './translations.json';

const $ = s => document.querySelector(s);
const esc = s => String(s ?? '').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const defaults = ['GAME','MOVIE','BOOK'].map((id,i)=>({id,label:['Games','Movies','Books'][i],icon:['GAMEPAD','FILM','BOOK'][i],createdAt:i}));
const stages = ['PLANNED','ACTIVE','DONE','PAUSED','DROPPED'];
const stageNames = {PLANNED:'Planned',ACTIVE:'In process',DONE:'Completed',PAUSED:'Paused',DROPPED:'Dropped'};
const themes = ['blocks','dots','glass','overcast'];
const themeNames = ['Blocks','Liquid dots','Liquid glass','Overcast'];
let db, state = {categories:structuredClone(defaults),entries:[]}, prefs = {theme:'overcast',appearance:'System',category:'GAME',filter:'',minRating:0,sort:'shelf',query:'',list:false,favorites:false,drawn:false};
const languages={en:'English',ru:'Русский',es:'Español',de:'Deutsch',fr:'Français',pt:'Português (Brasil)',ja:'日本語',zh:'简体中文'};
prefs.language=(navigator.language||'en').split('-')[0];
if(!languages[prefs.language])prefs.language='en';
const aliases={'Profile':'Profile and settings','Settings':'Profile and settings','+ Add':'Add entry','Title A–Z':'Title A–Z','Date':'By date','Shelf order':'Shelf order','Search library':'Search by title','All statuses':'All','☆ Favorites':'Favorites only','★ Favorites':'Favorites only','List':'List','Grid':'Grid','Original covers':'Original covers','Drawn covers':'Drawn covers'};
const russian={
'Library':'Библиотека','+ List':'+ Список','Manage lists':'Мои списки','Any rating':'Любая оценка','Nothing here yet. Add your first entry.':'Здесь пока пусто. Добавьте первую запись.','Next':'Далее','Switch between your lists here.':'Здесь можно переключаться между списками.','Filter by status or change the sort order.':'Выберите статус или порядок сортировки.','Add a title manually or search online.':'Добавьте запись вручную или найдите её в интернете.','Share the currently filtered list as an image.':'Сохраните выбранные записи в виде картинки.','Open settings to change themes or import and export a backup.':'В настройках можно сменить тему и перенести библиотеку через ZIP.','Category':'Категория','Find title online':'Найти в интернете','Cover URL':'Ссылка на обложку','Platform / author':'Платформа или автор','Minutes (movies)':'Длительность фильма в минутах','Genres / tags':'Жанры и теги','Completion date':'Дата завершения','Notes':'Заметки','Edit':'Изменить','Move':'Переместить','☆ Save':'☆ В закладки','★ Saved':'★ В закладках','Appearance':'Оформление','Theme':'Тема','Light':'Светлая','Statistics':'Статистика','Add repeat entry':'Добавить повторную запись','New category':'Новая категория','Create':'Создать','Search':'Поиск','Find a title':'Поиск по названию','Search title':'Название','Flip cover':'Перевернуть обложку','First entry':'Добавить первую запись','Import ZIP file':'Импортировать ZIP','Reset filters':'Сбросить фильтры','Add list':'Добавить список','Remove':'Скрыть','Move to list':'Переместить в список','Category name':'Название категории'};
for(const [key,ru] of Object.entries(russian))translations[key]={...translations[key],ru};
function localize(root){
  const lang=prefs.language;if(lang==='en')return;
  const walker=document.createTreeWalker(root,NodeFilter.SHOW_TEXT);
  const nodes=[];while(walker.nextNode())nodes.push(walker.currentNode);
  for(const n of nodes){
    if(n.parentElement?.closest('.card h3, .panel p, textarea, script, style'))continue;
    const key=n.textContent.trim(),value=translations[aliases[key]||key]?.[lang];
    if(value)n.textContent=n.textContent.replace(key,value);
  }
  root.querySelectorAll('[placeholder]').forEach(el=>{const key=el.placeholder,v=translations[aliases[key]||key]?.[lang];if(v)el.placeholder=v});
}
let modal = null, draft = null, editing = false, rating = null, selected = null, zoom = 2, showDrawing = false;
let guideStep=-1;
const guideItems=[
  ['[data-act="category"]','Switch between your lists here.'],
  ['#filter','Filter by status or change the sort order.'],
  ['[data-act="add"]','Add a title manually or search online.'],
  ['[data-act="share"]','Share the currently filtered list as an image.'],
  ['[data-act="profile"]','Open settings to change themes or import and export a backup.']
];
const request = indexedDB.open('index-it',1);
request.onupgradeneeded = () => request.result.createObjectStore('data');
request.onerror = () => alert('IndexedDB is unavailable.');
request.onsuccess = () => {
  db=request.result;
  const r=db.transaction('data').objectStore('data').get('library');
  r.onsuccess=()=>{if(r.result){state=r.result.state;prefs={...prefs,...r.result.prefs}}else if(!localStorage.getItem('index-guide-seen'))guideStep=0;render()};
};
function persist(){
  return new Promise((resolve,reject)=>{
    const tx=db.transaction('data','readwrite');
    tx.objectStore('data').put({state,prefs},'library');
    tx.oncomplete=resolve;tx.onerror=()=>reject(tx.error);
  }).catch(e=>{alert('Could not save library: '+e.message);throw e});
}
const save=()=>{persist().catch(()=>{});render()};
function category(){return state.categories.find(c=>c.id===prefs.category)||state.categories[0]}
function entry(id){return state.entries.find(e=>String(e.id)===String(id))}
function visible(){
  let list=state.entries.filter(e=>e.categoryId===category().id &&
    (!prefs.filter||e.stage===prefs.filter)&&(!prefs.favorites||e.favorite)&&(!prefs.minRating||(e.rating||0)>=prefs.minRating)&&
    e.title.toLocaleLowerCase().includes(prefs.query.toLocaleLowerCase()));
  return list.sort((a,b)=>prefs.sort==='title'?a.title.localeCompare(b.title):prefs.sort==='rating'?(b.rating??0)-(a.rating??0):prefs.sort==='date'?(b.finishedOn||'').localeCompare(a.finishedOn||''):(Number(a.shelfPosition)||0)-(Number(b.shelfPosition)||0));
}
const today=()=>{const d=new Date();return [d.getFullYear(),String(d.getMonth()+1).padStart(2,'0'),String(d.getDate()).padStart(2,'0')].join('-')};
const id=()=>String(Date.now())+String(Math.floor(Math.random()*1000)).padStart(3,'0');
const kind=c=>['GAME','MOVIE','BOOK'].includes(c.id)?c.id:'CUSTOM';
function image(e,detail=false){return (detail&&showDrawing?!prefs.drawn:prefs.drawn)?e.drawingData||'':e.coverData||e.drawingData||''}
function cover(e,detail=false){const src=image(e,detail);return src?'<img class="cover" alt="" src="'+esc(src)+'">':'<div class="cover">'+esc(e.title.slice(0,1))+'</div>'}
function monthLabel(date){if(!date)return 'Undated';const d=new Date(date+'T12:00:00');return Number.isNaN(d.valueOf())?'Undated':d.toLocaleDateString(undefined,{month:'long',year:'numeric'})}
function cardsMarkup(list){
  let last=null;
  return list.map(e=>{
    const month=monthLabel(e.finishedOn),divider=prefs.sort==='date'&&month!==last?'<div class="month-divider">'+button(month,'share-month','data-month="'+esc(month)+'"')+'</div>':'';
    last=month;
    const score=prefs.list?'<span class="score-dots">'+Array.from({length:10},(_,i)=>'<i class="'+(i<(e.rating||0)?'filled':'')+'"></i>').join('')+'</span>':'<small>'+(e.rating?e.rating+'/10':'—')+(e.favorite?' ★':'')+'</small>';
    return divider+'<article class="card" draggable="true" tabindex="0" data-act="detail" data-id="'+esc(e.id)+'">'+cover(e)+'<div><h3>'+esc(e.title)+'</h3><div class="row"><small>'+stageNames[e.stage]+'</small>'+score+'</div></div></article>';
  }).join('');
}
function button(label,action,extra=''){return '<button type="button" data-act="'+action+'" '+extra+'>'+esc(label)+'</button>'}
const activeCategories=()=>state.categories.filter(c=>!c.archived&&c.position!==Number.MAX_VALUE);
function symbol(icon){
  const paths={
    GAMEPAD:'M5 9h14l2 9-3 2-4-4h-4l-4 4-3-2z M8 11v4m-2-2h4 M16 12h1m1 3h1',
    FILM:'M3 9h18v12H3z M3 9l-1-4 17-3 1 4z M8 4l3 4m4-6 3 4 M10 12l5 3-5 3z',
    BOOK:'M5 3h14v18H5z M5 17h14 M8 3v14',
    DISC:'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6z M5 9l4-4',
    PRISM:'M12 3l9 6-4 11H7L3 9z M3 9h18 M12 3l-5 6 5 11 5-11z',
    ORBIT:'M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16z M3 16l18-8',
    STACK:'M4 7l8-4 8 4-8 4z M4 12l8 4 8-4 M4 17l8 4 8-4',
    TILES:'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
    WAVE:'M2 12c4-12 6 12 10 0s6 12 10 0',
    STEPS:'M3 20V15h6v-5h6V5h6v15z',CROSS:'M5 5l14 14M19 5L5 19'
  };
  return '<svg class="tab-icon" viewBox="0 0 24 24" aria-hidden="true"><path d="'+(paths[icon]||paths.PRISM)+'"/></svg>';
}
function tabs(){return activeCategories().map(c=>'<button type="button" aria-label="'+esc(c.label)+'" data-act="category" data-id="'+esc(c.id)+'" class="'+(category().id===c.id?'active':'')+'">'+symbol(c.icon)+'<span>'+esc(c.label)+'</span></button>').join('')+button('+ List','category-add')+button('Manage lists','categories')}
function render(){
  if(!db)return;
  document.documentElement.className=(prefs.appearance==='Dark'||prefs.appearance==='System'&&matchMedia('(prefers-color-scheme: dark)').matches?'dark ':'')+prefs.theme;
  document.documentElement.lang=prefs.language;
  if(!state.categories.length)state.categories=structuredClone(defaults);
  const list=visible();
  $('#app').innerHTML=`<header><h1>INDEX_IT</h1><button type="button" data-act="profile" aria-label="Profile">${prefs.avatar?'<img class="avatar" alt="" src="'+esc(prefs.avatar)+'">':'<span class="avatar default-avatar">●</span>'}</button>${button('+ Add','add','class="primary"')}</header>
  <main><div class="layout"><aside class="sidebar panel"><h3>Library</h3><nav>${tabs()}</nav><hr>${button('Settings','profile')}</aside>
  <section><nav class="mobile-tabs tabs">${tabs()} ${button('+','add','class="mobile-add" aria-label="Add entry"')}</nav><div class="hero"><div class="count">${String(list.length).padStart(2,'0')}</div><h2>${esc(category().label)}</h2></div>
  <div class="toolbar"><input id="search" placeholder="Search library" value="${esc(prefs.query)}">
  <select id="filter" aria-label="Status"><option value="">All statuses</option>${stages.map(s=>'<option '+(prefs.filter===s?'selected':'')+' value="'+s+'">'+stageNames[s]+'</option>').join('')}</select>
  <select id="min-rating" aria-label="Minimum rating"><option value="0">Any rating</option>${Array.from({length:10},(_,i)=>'<option value="'+(i+1)+'" '+(Number(prefs.minRating)===i+1?'selected':'')+'>'+(i+1)+'+/10</option>').join('')}</select>
  <select id="sort" aria-label="Sort">${[['shelf','Shelf order'],['title','Title A–Z'],['rating','Rating'],['date','Date']].map(([v,l])=>'<option '+(prefs.sort===v?'selected':'')+' value="'+v+'">'+l+'</option>').join('')}</select>
  ${button(prefs.favorites?'★ Favorites':'☆ Favorites','favorites')}${button(prefs.list?'Grid':'List','layout')}${button(prefs.drawn?'Original covers':'Drawn covers','drawn')}${button('−','zoom-out','aria-label="Smaller covers"')}${button('+','zoom-in','aria-label="Larger covers"')}${button('Share','share')}</div>
  <div id="cards" class="${prefs.list?'list':zoom===1?'cinema':'grid'}" style="${!prefs.list?'--min:'+([0,360,170,110,90,75,60][zoom]||170)+'px':''}">
  ${cardsMarkup(list)||'<div class="panel placeholder">Nothing here yet. Add your first entry.</div>'}</div>${zoom===1&&!prefs.list&&list.length?button('Shuffle','shuffle'):''}</section></div></main><div id="modal"></div>`;
  const empty=$('.placeholder');
  if(empty){
    const filtered=state.entries.some(e=>e.categoryId===category().id);
    empty.innerHTML='<h3>'+(filtered?'No matches':'Nothing here yet')+'</h3><div class="row">'+(filtered?button('Reset filters','reset-filter'):button('First entry','add','class="primary"')+button('Import ZIP file','import'))+'</div>';
  }
  if(modal) drawModal();
  localize($('#app'));
  if(guideStep>=0&&!modal)renderGuide();
}
function renderGuide(){
  const [selector,description]=guideItems[guideStep],target=[...document.querySelectorAll(selector)].find(x=>x.getClientRects().length);
  target?.classList.add('guide-target');
  const box=document.createElement('aside');box.className='guide-box panel';
  box.innerHTML='<small>'+(guideStep+1)+' / '+guideItems.length+'</small><p>'+esc(description)+'</p><div class="row">'+button('Skip','guide-skip')+button(guideStep===guideItems.length-1?'Done':'Next','guide-next','class="primary"')+'</div>';
  $('#app').append(box);localize(box);
}
function finishGuide(){guideStep=-1;localStorage.setItem('index-guide-seen','1');render()}
function dialog(content){$('#modal').innerHTML='<div class="overlay"><section role="dialog" aria-modal="true" class="panel dialog">'+content+'</section></div>';localize($('#modal'))}
function close(){modal=null;draft=null;selected=null;render()}
function ratingButtons(value){return '<div class="rating">'+Array.from({length:10},(_,i)=>button(i+1,'rate','data-value="'+(i+1)+'" class="'+(value>=i+1?'on':'')+'"')).join('')+'</div>'}
function drawModal(){
  if(modal==='profile'){
    dialog('<div class="row"><h2>Settings</h2><span class="spacer"></span>'+button('Close','close')+'</div><div class="fields"><label>Appearance<select id="appearance">'+['Light','System','Dark'].map(v=>'<option value="'+v+'" '+(prefs.appearance===v?'selected':'')+'>'+v+'</option>').join('')+'</select></label><label>Theme<select id="theme">'+themes.map((v,i)=>'<option value="'+v+'" '+(prefs.theme===v?'selected':'')+'>'+themeNames[i]+'</option>').join('')+'</select></label><label>Language<select id="language">'+Object.entries(languages).map(([v,l])=>'<option value="'+v+'" '+(prefs.language===v?'selected':'')+'>'+l+'</option>').join('')+'</select></label><div class="row">'+button('Export library','export')+button('Import library','import')+'</div>'+button('Statistics','stats')+'</div>');
    $('#modal .fields').insertAdjacentHTML('afterbegin','<label>Profile name<input id="profile-name" maxlength="60" value="'+esc(prefs.name||'')+'"></label><label>Choose profile photo<input id="avatar-file" type="file" accept="image/*"></label>'+(prefs.avatar?button('Remove profile photo?','avatar-remove'):''));
    $('#modal .fields').insertAdjacentHTML('beforeend',button('Replay tutorial','guide-start'));
    localize($('#modal'));
  } else if(modal==='detail'){
    const e=entry(selected);if(!e)return close();
    dialog('<div class="row"><h2>'+esc(e.title)+'</h2><span class="spacer"></span>'+button('Close','close')+'</div><div class="detail"><div>'+cover(e,true)+(e.drawingData?button('Flip cover','flip'):'')+'</div><div class="fields"><label>Status<select id="detail-status">'+stages.map(s=>'<option value="'+s+'" '+(s===e.stage?'selected':'')+'>'+stageNames[s]+'</option>').join('')+'</select></label><label>Rating</label>'+ratingButtons(e.rating)+'<p>'+esc(e.description)+'</p><small>'+esc(e.finishedOn)+'</small>'+notes(e)+'<div class="row">'+button(e.favorite?'★ Saved':'☆ Save','favorite')+button('Edit','edit')+button('Move','move')+button('Draw cover','draw')+button('Delete','delete','class="danger"')+'</div>'+button('Add repeat entry','repeat')+'</div></div>');
  } else if(modal==='form'){
    const e=draft;
    dialog('<div class="row"><h2>'+(editing?'Edit entry':'New entry')+'</h2><span class="spacer"></span>'+button('Close','close')+'</div><form id="entry-form" class="fields"><label>Category<select name="categoryId">'+activeCategories().map(c=>'<option value="'+esc(c.id)+'" '+(c.id===e.categoryId?'selected':'')+'>'+esc(c.label)+'</option>').join('')+'</select></label><label>Title<input name="title" required maxlength="1024" value="'+esc(e.title)+'"></label>'+button('Find title online','discover','type="button"')+'<label>Cover<input type="file" id="cover-file" accept="image/*"></label><label>Cover URL<input name="coverUrl" type="url" placeholder="https://"></label><div id="cover-preview"></div><label>Year<input name="year" type="number" min="0" max="9999" value="'+esc(e.year||'')+'"></label><label>Platform / author<input name="extra" value="'+esc(e.platform||e.author||'')+'"></label><label>Minutes (movies)<input name="minutes" type="number" min="1" value="'+esc(e.minutes||'')+'"></label><label>Genres / tags<input name="genres" value="'+esc(e.genres)+'"></label><label>Status<select name="stage">'+stages.map(s=>'<option value="'+s+'" '+(s===e.stage?'selected':'')+'>'+stageNames[s]+'</option>').join('')+'</select></label><label>Rating</label>'+ratingButtons(rating)+'<label>Completion date<input type="date" name="finishedOn" value="'+esc(e.finishedOn||today())+'"></label><label>Notes<textarea name="description" maxlength="20000">'+esc(e.description)+'</textarea></label><button class="primary" type="submit">Save</button></form>');
  } else if(modal==='draw') drawCanvas();
  else if(modal==='stats'){
    dialog('<div class="row"><h2>Statistics</h2><span class="spacer"></span>'+button('Close','close')+'</div>'+state.categories.map(c=>'<p>'+esc(c.label)+' · '+state.entries.filter(e=>e.categoryId===c.id).length+'</p>').join('')+'<p>Total · '+state.entries.length+'</p>');
  } else if(modal==='move'){
    dialog('<h2>Move to list</h2>'+activeCategories().map(c=>button(c.label,'move-to','data-id="'+esc(c.id)+'"')).join(' ')+button('Cancel','detail-back'));
  } else if(modal==='categories'){
    dialog('<div class="row"><h2>Manage lists</h2><span class="spacer"></span>'+button('Close','close')+'</div>'+activeCategories().map((c,i)=>'<div class="row panel"><span class="spacer">'+esc(c.label)+'</span>'+button('↑','list-up','data-id="'+esc(c.id)+'" '+(i===0?'disabled':''))+button('Remove','list-remove','data-id="'+esc(c.id)+'" '+(activeCategories().length===1?'disabled':''))+'</div>').join('')+button('Add list','category-add'));
  } else if(modal==='discover'){
    dialog('<div class="row"><h2>Find a title</h2><span class="spacer"></span>'+button('Close','close')+'</div><form id="catalog-form" class="toolbar"><input name="term" required placeholder="Search title"><button class="primary">Search</button></form><div id="results"></div>');
  } else if(modal==='category-add'){
    dialog('<h2>New category</h2>'+state.categories.filter(c=>c.archived).map(c=>button('Restore '+c.label,'restore-list','data-id="'+esc(c.id)+'"')).join(' ')+'<form id="category-form" class="fields"><input name="label" required maxlength="48" placeholder="Category name"><select name="icon">'+['PRISM','BOOK','FILM','GAMEPAD','DISC','STACK','TILES','WAVE','ORBIT','STEPS','CROSS'].map(i=>'<option>'+i+'</option>').join('')+'</select><button class="primary">Create</button>'+button('Cancel','close','type="button"')+'</form>');
  }
}
function notes(e){let n=[];try{n=JSON.parse(e.history||'[]')}catch{}return n.map(v=>'<div class="panel"><small>'+esc(v.date)+'</small><p>'+esc(v.text)+'</p>'+button('Edit','note-edit','data-id="'+esc(v.id)+'"')+button('Delete','note-delete','data-id="'+esc(v.id)+'"')+'</div>').join('')}
function openForm(e){editing=!!e;draft=e?structuredClone(e):{id:id(),title:'',categoryId:category().id,stage:'DONE',finishedOn:today(),description:'',favorite:false,year:0};rating=draft.rating||null;modal='form';render()}
function fileData(file){return new Promise((res,rej)=>{const r=new FileReader();r.onload=()=>res(r.result);r.onerror=rej;r.readAsDataURL(file)})}
async function imageUrl(url){const r=await fetch(url);if(!r.ok)throw Error('Image download failed');return fileData(await r.blob())}
document.addEventListener('click',async ev=>{
  const b=ev.target.closest('[data-act]');if(!b){if(ev.target.classList.contains('overlay'))close();return}
  const a=b.dataset.act, e=entry(selected);
  switch(a){
    case 'close':return close();
    case 'category':prefs.category=b.dataset.id;prefs.query='';return save();
    case 'category-add':if(activeCategories().length>=4)return alert('Maximum four categories');modal=a;break;
    case 'categories':modal=a;break;
    case 'list-up':{const list=activeCategories(),i=list.findIndex(c=>c.id===b.dataset.id);if(i>0){const a=state.categories.indexOf(list[i]),z=state.categories.indexOf(list[i-1]);[state.categories[a],state.categories[z]]=[state.categories[z],state.categories[a]];await persist()}break}
    case 'list-remove':{const c=state.categories.find(x=>x.id===b.dataset.id);if(activeCategories().length>1&&confirm('Hide this list? Its entries will be kept and can be restored.')){c.archived=true;delete c.position;prefs.category=activeCategories()[0].id;await persist()}break}
    case 'restore-list':{const c=state.categories.find(x=>x.id===b.dataset.id);if(!c||activeCategories().length>=4)return;c.archived=false;delete c.position;prefs.category=c.id;return closeAfterSave()}
    case 'discover':{const f=new FormData($('#entry-form'));Object.assign(draft,{title:f.get('title'),categoryId:f.get('categoryId'),description:f.get('description'),year:Number(f.get('year')),stage:f.get('stage'),finishedOn:f.get('finishedOn'),genres:f.get('genres'),platform:f.get('extra'),author:f.get('extra'),minutes:Number(f.get('minutes'))});catalogCategory=String(f.get('categoryId'));modal=a;break}
    case 'catalog-select':{const result=catalogResults[Number(b.dataset.id)];if(!result)return;Object.assign(draft,result);modal='form';render();return}
    case 'erase':fillMode=false;eraser=!eraser;return updatePaintTool();
    case 'trace':{const canvas=$('#paint');if(!e.coverData)return alert(translations['No covers found']?.[prefs.language]||'No covers found');const on=b.classList.toggle('active');canvas.style.backgroundImage=on?'linear-gradient(#ffffffaa,#ffffffaa),url("'+e.coverData+'")':'';canvas.style.backgroundSize='100% 100%';return}
    case 'undo':return undoPaint();
    case 'redo':return redoPaint();
    case 'fill':fillMode=!fillMode;eraser=false;return updatePaintTool();
    case 'profile':case 'stats':modal=a;break;
    case 'guide-start':modal=null;guideStep=0;break;
    case 'guide-skip':return finishGuide();
    case 'guide-next':if(++guideStep>=guideItems.length)return finishGuide();break;
    case 'avatar-remove':if(confirm('Remove profile photo?')){delete prefs.avatar;await persist()}break;
    case 'reset-filter':Object.assign(prefs,{query:'',filter:'',favorites:false,minRating:0});return save();case 'add':return openForm();
    case 'detail':selected=b.dataset.id;showDrawing=false;modal='detail';break;
    case 'edit':return openForm(e);
    case 'move':modal='move';break;
    case 'detail-back':modal='detail';break;
    case 'move-to':{const c=state.categories.find(x=>x.id===b.dataset.id);if(!c)return;e.categoryId=c.id;e.shelfPosition=Math.max(0,...state.entries.filter(x=>x!==e&&x.categoryId===c.id).map(x=>Number(x.shelfPosition)||0))+1;prefs.category=c.id;await persist();modal='detail';break}
    case 'flip':showDrawing=!showDrawing;break;
    case 'note-edit':case 'note-delete':{let n=[];try{n=JSON.parse(e.history||'[]')}catch{}const item=n.find(v=>v.id===b.dataset.id);if(!item)return;if(a==='note-delete'){if(!confirm('Delete this entry?'))return;n=n.filter(v=>v!==item)}else{const text=prompt('Notes',item.text),date=prompt('Date (YYYY-MM-DD)',item.date);if(text===null||!date||!/^\d{4}-\d\d-\d\d$/.test(date))return;item.text=text;item.date=date;n.sort((a,b)=>a.date.localeCompare(b.date))}e.history=JSON.stringify(n);await persist();break}
    case 'rate':{const n=Number(b.dataset.value);if(modal==='form'){rating=rating===n?null:n;document.querySelectorAll('.rating button').forEach(x=>x.classList.toggle('on',Number(x.dataset.value)<=rating));return}if(e){e.rating=e.rating===n?null:n;await persist()}break}
    case 'favorite':e.favorite=!e.favorite;await persist();break;
    case 'delete':if(confirm('Permanently delete this entry?')){state.entries=state.entries.filter(v=>v!==e);return closeAfterSave()}return;
    case 'repeat':{let date=prompt('Completion date (YYYY-MM-DD)',today());if(!date||!/^\d{4}-\d\d-\d\d$/.test(date))return;let text=prompt('Notes','')??'';let n=[];try{n=JSON.parse(e.history||'[]')}catch{}n.push({id:id(),date,text});n.sort((a,b)=>a.date.localeCompare(b.date));e.history=JSON.stringify(n);await persist();break}
    case 'draw':modal='draw';break;
    case 'favorites':prefs.favorites=!prefs.favorites;return save();
    case 'layout':prefs.list=!prefs.list;return save();
    case 'zoom-in':zoom=Math.max(1,zoom-1);prefs.list=false;return render();
    case 'zoom-out':zoom=Math.min(6,zoom+1);prefs.list=false;return render();
    case 'shuffle':{const cards=[...document.querySelectorAll('.cinema .card')];if(cards.length)cards[Math.floor(Math.random()*cards.length)].scrollIntoView({behavior:'smooth',block:'nearest',inline:'center'});return}
    case 'drawn':prefs.drawn=!prefs.drawn;return save();
    case 'import':$('#import').click();return;
    case 'export':return exportZip();
    case 'share':return shareImage();
    case 'share-month':return shareImage(visible().filter(e=>monthLabel(e.finishedOn)===b.dataset.month));
    case 'draw-clear':return clearCanvas();
    case 'draw-save':return saveCanvas();
  }
  render();
});
async function closeAfterSave(){await persist();close()}
document.addEventListener('change',async ev=>{
  const t=ev.target;
  if(t.id==='filter')prefs.filter=t.value;
  else if(t.id==='min-rating')prefs.minRating=Number(t.value);
  else if(t.id==='sort')prefs.sort=t.value;
  else if(t.id==='appearance')prefs.appearance=t.value;
  else if(t.id==='theme')prefs.theme=t.value;
  else if(t.id==='language')prefs.language=t.value;
  else if(t.id==='profile-name'){prefs.name=t.value;await persist();return}
  else if(t.id==='avatar-file'&&t.files[0])prefs.avatar=await fileData(t.files[0]);
  else if(t.id==='detail-status'){entry(selected).stage=t.value;await persist();return}
  else if(t.id==='cover-file'&&t.files[0]){draft.coverData=await fileData(t.files[0]);$('#cover-preview').innerHTML='<img width="80" src="'+esc(draft.coverData)+'">';return}
  else return;
  save();
});
document.addEventListener('input',ev=>{if(ev.target.id==='search'){prefs.query=ev.target.value;persist();const pos=ev.target.selectionStart;render();$('#search').focus();$('#search').setSelectionRange(pos,pos)}});
document.addEventListener('submit',async ev=>{
  ev.preventDefault();const form=ev.target, f=Object.fromEntries(new FormData(form));
  if(form.id==='catalog-form')return searchCatalog(f.term);
  if(form.id==='category-form'){
    const c={id:'user/'+f.label.trim().toLowerCase(),label:f.label.trim(),icon:f.icon,createdAt:Date.now()};
    if(state.categories.some(x=>x.id===c.id))return alert('Category already exists');
    state.categories.push(c);prefs.category=c.id;return closeAfterSave();
  }
  if(form.id!=='entry-form')return;
  try{
    const c=state.categories.find(c=>c.id===f.categoryId);
    const e={...draft,title:f.title.trim(),categoryId:c.id,kind:editing?draft.kind:kind(c),year:Number(f.year)||0,stage:f.stage,rating,finishedOn:f.finishedOn||null,description:f.description,genres:f.genres,platform:null,author:null,minutes:null};
    if(e.kind==='GAME')e.platform=f.extra||null;
    if(e.kind==='BOOK')e.author=f.extra||null;
    if(e.kind==='MOVIE')e.minutes=Number(f.minutes)||null;
    if(f.coverUrl||draft.remoteCover){try{e.coverData=await imageUrl(f.coverUrl||draft.remoteCover)}catch{if(f.coverUrl)throw Error('Cover could not be downloaded');alert('Cover unavailable; entry saved without it.')}}
    delete e.remoteCover;
    if(!e.title)return;
    if(!editing)e.shelfPosition=Date.now();
    state.entries=state.entries.filter(x=>x.id!==e.id);state.entries.push(e);
    prefs.category=c.id;if(!editing)Object.assign(prefs,{query:'',filter:'',favorites:false,minRating:0});await closeAfterSave();
  }catch(e){alert(e.message)}
});
document.addEventListener('keydown',ev=>{if(ev.key==='Escape'&&modal)close();if(ev.key==='Enter'&&ev.target.matches('.card')){selected=ev.target.dataset.id;modal='detail';render()}});
let dragged;
document.addEventListener('dragstart',e=>{dragged=e.target.closest('.card')?.dataset.id});
document.addEventListener('dragover',e=>{if(e.target.closest('.card'))e.preventDefault()});
document.addEventListener('drop',e=>{const target=e.target.closest('.card')?.dataset.id;if(!dragged||!target||prefs.sort!=='shelf')return;e.preventDefault();const list=visible(),a=list.findIndex(x=>String(x.id)===dragged),b=list.findIndex(x=>String(x.id)===target);if(a<0||b<0)return;list.splice(b,0,list.splice(a,1)[0]);list.forEach((x,i)=>x.shelfPosition=i);dragged=null;save()});
let pinch=0;
document.addEventListener('touchstart',e=>{if(e.touches.length===2&&!modal)pinch=Math.hypot(e.touches[0].clientX-e.touches[1].clientX,e.touches[0].clientY-e.touches[1].clientY)},{passive:true});
document.addEventListener('touchend',e=>{if(!pinch)return;if(e.touches.length===1){return}pinch=0},{passive:true});
document.addEventListener('touchmove',e=>{if(!pinch||e.touches.length!==2)return;const d=Math.hypot(e.touches[0].clientX-e.touches[1].clientX,e.touches[0].clientY-e.touches[1].clientY);if(d>pinch*1.22||d<pinch*.82){zoom=Math.max(1,Math.min(6,zoom+(d>pinch?-1:1)));pinch=d;render()}},{passive:true});

function download(blob,name){
  const url=URL.createObjectURL(blob), a=document.createElement('a');
  a.href=url;a.download=name;a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);
}
async function jpeg(src){
  const img=new Image();img.src=src;await img.decode();
  const c=document.createElement('canvas'), scale=Math.min(1,1600/Math.max(img.width,img.height));
  c.width=Math.max(1,Math.round(img.width*scale));c.height=Math.max(1,Math.round(img.height*scale));
  c.getContext('2d').drawImage(img,0,0,c.width,c.height);
  const blob=await new Promise(r=>c.toBlob(r,'image/jpeg',.9));
  return new Uint8Array(await blob.arrayBuffer());
}
async function exportZip(){
  try{
    const files={}, entries=[];
    for(const e of state.entries){
      const {coverData,drawingData}=e;
      const record={id:String(e.id),title:e.title,kind:e.kind,categoryId:e.categoryId,
        shelfPosition:String(e.shelfPosition||0),year:Number(e.year)||0,stage:e.stage,
        favorite:!!e.favorite,description:e.description||'',cover:!!coverData,drawing:!!drawingData};
      for(const key of ['rating','platform','author','minutes','history','finishedOn','catalogId','creator','genres']){
        if(e[key]!==null&&e[key]!==undefined&&e[key]!=='')record[key]=e[key];
      }
      entries.push(record);
      if(coverData)files['covers/'+e.id+'.jpg']=await jpeg(coverData);
      if(drawingData){
        const img=new Image();img.src=drawingData;await img.decode();
        const c=document.createElement('canvas');c.width=img.width;c.height=img.height;c.getContext('2d').drawImage(img,0,0);
        const blob=await new Promise(r=>c.toBlob(r,'image/png'));
        files['drawings/'+e.id+'.png']=new Uint8Array(await blob.arrayBuffer());
      }
    }
    const categories=state.categories.map(c=>({id:c.id,label:c.label,icon:c.icon,createdAt:c.createdAt||0,...(c.archived?{archived:true}:{})}));
    files['library.json']=strToU8(JSON.stringify({format:'dev.folio.library/6',categories,entries}));
    download(new Blob([zipSync(files)],{type:'application/zip'}),'INDEX_IT.zip');
  }catch(e){alert('Export failed: '+e.message)}
}
function dataUrl(bytes,type){
  let s='';for(let i=0;i<bytes.length;i+=8192)s+=String.fromCharCode(...bytes.subarray(i,i+8192));
  return 'data:'+type+';base64,'+btoa(s);
}
$('#import').addEventListener('change',async ev=>{
  const file=ev.target.files[0];ev.target.value='';if(!file)return;
  try{
    if(file.size>1024**3)throw Error('Archive too large');
    let total=0;
    const files=unzipSync(new Uint8Array(await file.arrayBuffer()),{filter:f=>{
      total+=f.originalSize;if(total>128*1024**2)throw Error('Expanded archive too large');
      return /^(library\.json|covers\/\d+\.jpg|drawings\/\d+\.png)$/.test(f.name);
    }});
    const m=JSON.parse(strFromU8(files['library.json']));
    if(!/^dev\.folio\.library\/[1-6]$/.test(m.format)||!Array.isArray(m.entries)||!Array.isArray(m.categories)||!m.categories.length)throw Error('Unsupported archive');
    const categories=m.categories.filter(c=>typeof c.id==='string'&&typeof c.label==='string');
    if(!categories.length||m.entries.length>50000)throw Error('Invalid library');
    const entries=m.entries.map(e=>{
      if(!/^\d+$/.test(String(e.id))||typeof e.title!=='string'||!stages.includes(e.stage)||!categories.some(c=>c.id===e.categoryId))throw Error('Invalid entry');
      const jpg=files['covers/'+e.id+'.jpg'],png=files['drawings/'+e.id+'.png'];
      return {...e,id:String(e.id),coverData:jpg?dataUrl(jpg,'image/jpeg'):'',drawingData:png?dataUrl(png,'image/png'):''};
    });
    if(!confirm('Replace the current library with this backup? Export first if you need to keep it.'))return;
    const previous=state;state={categories,entries};prefs.category=categories.find(c=>!c.archived)?.id||categories[0].id;
    try{await persist()}catch(e){state=previous;throw e}
    close();
  }catch(e){alert('Import failed: '+e.message)}
});

let strokes=[], future=[], painting=false, brushColor='#3169b1', brushSize=8, eraser=false,fillMode=false;
function drawCanvas(){
  dialog('<div class="row"><h2>Draw cover</h2><span class="spacer"></span>'+button('Close','close')+'</div><canvas id="paint" width="500" height="704"></canvas><div class="toolbar"><input id="brush-color" type="color" value="'+brushColor+'"><select id="brush-size">'+[3,8,18,36].map(n=>'<option '+(n===brushSize?'selected':'')+'>'+n+'</option>').join('')+'</select>'+button('Eraser','erase')+button('Fill','fill')+button('Onion skin','trace')+button('Undo','undo')+button('Redo','redo')+button('Clear','draw-clear')+button('Save','draw-save','class="primary"')+'</div>');
  strokes=[];future=[];const canvas=$('#paint'),ctx=canvas.getContext('2d');
  const existing=entry(selected)?.drawingData;
  if(existing){const img=new Image();img.onload=()=>{if(!strokes.length)ctx.drawImage(img,0,0,500,704)};img.src=existing}
  updatePaintTool();
  const point=e=>{const r=canvas.getBoundingClientRect();return [(e.clientX-r.left)*canvas.width/r.width,(e.clientY-r.top)*canvas.height/r.height]};
  canvas.onpointerdown=e=>{canvas.setPointerCapture(e.pointerId);rememberPaint(ctx);const [x,y]=point(e);if(fillMode){flood(ctx,Math.floor(x),Math.floor(y));return}painting=true;ctx.globalCompositeOperation=eraser?'destination-out':'source-over';ctx.beginPath();ctx.moveTo(x,y);ctx.lineCap='round';ctx.lineJoin='round';ctx.strokeStyle=brushColor;ctx.lineWidth=brushSize;ctx.lineTo(x+.01,y);ctx.stroke()};
  canvas.onpointermove=e=>{if(painting){ctx.lineTo(...point(e));ctx.stroke()}};
  canvas.onpointerup=canvas.onpointercancel=()=>{painting=false;ctx.globalCompositeOperation='source-over'};
}
function rememberPaint(ctx){strokes.push(ctx.getImageData(0,0,500,704));if(strokes.length>20)strokes.shift();future=[]}
function updatePaintTool(){document.querySelector('[data-act="erase"]')?.classList.toggle('active',eraser);document.querySelector('[data-act="fill"]')?.classList.toggle('active',fillMode)}
function undoPaint(){const ctx=$('#paint').getContext('2d');if(strokes.length){future.push(ctx.getImageData(0,0,500,704));ctx.putImageData(strokes.pop(),0,0)}}
function redoPaint(){const ctx=$('#paint').getContext('2d');if(future.length){strokes.push(ctx.getImageData(0,0,500,704));ctx.putImageData(future.pop(),0,0)}}
function flood(ctx,x,y){
  if(x<0||y<0||x>=500||y>=704)return;
  const im=ctx.getImageData(0,0,500,704),d=im.data,start=(y*500+x)*4;
  const old=Array.from(d.slice(start,start+4)),hex=brushColor.slice(1),color=[parseInt(hex.slice(0,2),16),parseInt(hex.slice(2,4),16),parseInt(hex.slice(4,6),16),255];
  if(old.every((v,i)=>v===color[i]))return;
  const stack=[start/4],seen=new Uint8Array(500*704);
  while(stack.length){const n=stack.pop();if(n<0||n>=seen.length||seen[n])continue;seen[n]=1;const i=n*4;if(!old.every((v,j)=>Math.abs(d[i+j]-v)<32))continue;
    d.set(color,i);if(n%500)stack.push(n-1);if(n%500<499)stack.push(n+1);stack.push(n-500,n+500);
  }ctx.putImageData(im,0,0);
}
document.addEventListener('change',e=>{if(e.target.id==='brush-color'){brushColor=e.target.value;eraser=false}if(e.target.id==='brush-size')brushSize=Number(e.target.value)});
function clearCanvas(){if(!confirm('Clear canvas?'))return;const ctx=$('#paint').getContext('2d');rememberPaint(ctx);ctx.clearRect(0,0,500,704)}
async function saveCanvas(){entry(selected).drawingData=$('#paint').toDataURL('image/png');await persist();modal='detail';render()}
// Canvas export contains only the current category, search and status filters.
async function shareImage(list=visible()){
  if(!list.length)return alert('Nothing to share');
  const c=document.createElement('canvas'),w=900,cols=prefs.list?1:3,row=prefs.list?80:400;
  c.width=w;c.height=150+Math.ceil(list.length/cols)*row;
  if(c.height>16000)return alert('Too many entries for one image. Narrow the filter.');
  const ctx=c.getContext('2d'),style=getComputedStyle(document.documentElement);
  ctx.fillStyle=style.getPropertyValue('--bg');ctx.fillRect(0,0,w,c.height);
  ctx.fillStyle=style.getPropertyValue('--ink');ctx.font='bold 32px system-ui';ctx.fillText('INDEX_IT · '+category().label+' · '+list.length,24,55);
  ctx.font='20px system-ui';ctx.fillText([prefs.filter?stageNames[prefs.filter]:'All',prefs.favorites?'Favorites':'',prefs.minRating?prefs.minRating+'+/10':'',prefs.query,prefs.sort].filter(Boolean).join(' · '),24,95,850);
  for(let i=0;i<list.length;i++){
    const e=list[i],x=20+(i%cols)*Math.floor((w-40)/cols),y=130+Math.floor(i/cols)*row;
    if(!prefs.list&&image(e)){try{const img=new Image();img.src=image(e);await img.decode();ctx.drawImage(img,x,y,270,340)}catch{}}
    ctx.fillStyle=style.getPropertyValue('--ink');ctx.font='18px system-ui';
    ctx.fillText(e.title.slice(0,28)+' · '+(e.rating||'—')+'/10',x,y+(prefs.list?25:362),prefs.list?850:275);
    ctx.fillText(stageNames[e.stage],x,y+(prefs.list?49:385));
  }
  c.toBlob(blob=>{if(blob)download(blob,'INDEX_IT-library.png')},'image/png');
}

let catalogResults=[],catalogCategory='GAME';
async function searchCatalog(term){
  const out=$('#results');out.textContent='Searching…';
  const c=state.categories.find(x=>x.id===catalogCategory),k=kind(c||category());
  const lang=prefs.language||'en';
  try{
    let results=[];
    if(k==='BOOK'){
      const r=await fetch('https://openlibrary.org/search.json?limit=12&fields=title,author_name,first_publish_year,cover_i&q='+encodeURIComponent(term));
      if(!r.ok)throw Error('Open Library unavailable');
      results=(await r.json()).docs.map(x=>({title:x.title,author:x.author_name?.[0]||'',year:x.first_publish_year||0,remoteCover:x.cover_i?'https://covers.openlibrary.org/b/id/'+x.cover_i+'-L.jpg':''}));
    }else{
      const base='https://www.wikidata.org/w/api.php?origin=*&format=json&action=wbsearchentities&language='+encodeURIComponent(lang)+'&limit=20&search=';
      const r=await fetch(base+encodeURIComponent(term));if(!r.ok)throw Error('Wikidata unavailable');
      const ids=(await r.json()).search.map(x=>x.id);
      if(ids.length){
        const q=await fetch('https://www.wikidata.org/w/api.php?origin=*&format=json&action=wbgetentities&props=labels%7Cclaims&languages='+encodeURIComponent(lang+'|en')+'&ids='+ids.join('%7C'));
        if(!q.ok)throw Error('Wikidata unavailable');
        const entities=(await q.json()).entities;
        for(const id of ids){
          const x=entities[id],claims=x.claims||{},types=(claims.P31||[]).map(v=>v.mainsnak?.datavalue?.value?.id);
          if(k==='GAME'&&!types.some(t=>['Q7889','Q1337071','Q7058673'].includes(t)))continue;
          if(k==='MOVIE'&&!types.some(t=>['Q11424','Q5398426','Q15416','Q24856'].includes(t)))continue;
          const date=claims.P577?.[0]?.mainsnak?.datavalue?.value?.time||'';
          const pic=claims.P18?.[0]?.mainsnak?.datavalue?.value;
          results.push({title:x.labels?.[lang]?.value||x.labels?.en?.value||id,year:Number(date.slice(1,5))||0,remoteCover:pic?'https://commons.wikimedia.org/wiki/Special:FilePath/'+encodeURIComponent(pic)+'?width=700':'',catalogId:id});
        }
      }
    }
    catalogResults=results;
    out.innerHTML=results.length?results.map((x,i)=>'<div class="row panel"><span class="spacer">'+esc(x.title)+' · '+(x.year||'—')+'</span>'+button('Use','catalog-select','data-id="'+i+'"')+'</div>').join(''):'No matching results. You can enter the title manually.';
  }catch(e){out.textContent='Search unavailable: '+e.message}
}

