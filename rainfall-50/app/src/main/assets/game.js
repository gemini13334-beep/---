'use strict';
const resources = {
  water:['💧','Вода'], food:['🥫','Еда'], wood:['🪵','Доски'], scrap:['⚙','Металлолом'],
  cloth:['▧','Ткань'], wire:['ϟ','Провод'], battery:['🔋','Батареи'], filter:['◉','Уголь'],
  seed:['🌱','Семена'], bottle:['♧','Канистры'], medicine:['✚','Аптечки']
};
const zones = [
  ['Жилой блок','Коридор пахнет мокрым бетоном. За дверями ещё остались запасы.','hall',['wood','cloth','food','water','scrap','wire'],['Квартира','Квартира','Кладовая']],
  ['Коммунальные этажи','На лестнице слышно, как вода бежит по стоякам.','utility',['water','filter','bottle','wire','cloth','scrap'],['Квартира','Прачечная','Щитовая']],
  ['Мастерские','В столярной ещё уцелели инструменты и сухие доски.','workshop',['scrap','wood','wire','battery','bottle','cloth'],['Квартира','Столярная','Склад']],
  ['Медицинский блок','Жильцы устроили здесь лазарет в первые месяцы дождя.','clinic',['medicine','cloth','food','water','filter','battery'],['Квартира','Лазарет','Медсклад']],
  ['Верхние теплицы','Между окнами висят лампы. Под ними всё ещё растут травы.','garden',['seed','food','water','bottle','filter','wood'],['Квартира','Теплица','Кладовая']],
  ['Крыша','За парапетом — затопленный город. Вдалеке мигает огонь.','city',['bottle','wire','battery','scrap','wood','food'],['Мансарда','Антенная','Склад крыши']]
];
const recipes = {
  bed:['▤','Сухая лежанка','Отдых восстанавливает больше сил и здоровья.',{cloth:3,wood:2}],
  purifier:['◉','Фильтр дождевой воды','Собирает воду каждые 12 действий.',{filter:2,scrap:3,bottle:1}],
  heater:['♨','Обогреватель','Согревает при каждом отдыхе.',{scrap:5,wire:2,battery:1}],
  solar:['ϟ','Ветрогенератор','Даёт батареи каждые 12 действий.',{scrap:6,wire:4,wood:3}],
  garden:['🌱','Грядка','Открывает посадку в квартире и на крыше.',{seed:2,wood:4,water:2}],
  raft:['≈','Плот','Открывает вылазки в соседние дома.',{wood:10,bottle:4,cloth:4}],
  radio:['◈','Радиомаяк','На крыше передаёт сигнал спасателям.',{wire:5,battery:3,scrap:6}],
  sun:['☀','Карманное солнце','Даёт квартире ровный солнечный свет и мягкое тепло. Дома отдых лечит лучше, а растения растут быстрее и дают больше еды.',{scrap:12,wire:8,battery:5}]
};
const trips = [
  ['Соседняя башня','Сухие припасы в бывшем магазине.',{water:4,food:4,medicine:1}],
  ['Дом с синей крышей','В гараже сохранились инструменты.',{scrap:6,wood:4,bottle:2}],
  ['Станция связи','Маяк всё ещё работает от резервного питания.',{battery:4,wire:5,filter:2}]
];
const shops = [
  ['Продуктовый','До магазина можно дойти по двору.',{food:4,water:3}],
  ['Хозяйственный','На полках остались крепёж и канистры.',{bottle:2,wood:4,filter:2,wire:2}],
  ['Садовый киоск','Семена в закрытых пакетах ещё сухие.',{seed:5,cloth:2}],
  ['Аптека','Поднимись по крыльцу, пока его видно из воды.',{medicine:2,water:2}]
];
const traders = [
  ['Мира, фельдшер','«Принеси чистую воду для перевязок».',{water:2},{medicine:1,cloth:2},1],
  ['Антон, электрик','«Из металлолома можно восстановить щитовую».',{scrap:3},{wire:2,battery:1},5],
  ['Лида, садовод','«Поделюсь семенами за еду для соседей».',{food:2},{seed:2,filter:1},8],
  ['Сава, лодочник','«Нужны доски для мостков. Отдам канистры».',{wood:3},{bottle:2,water:1},12]
];
const plots = {
  flat:['Подоконник в квартире',1,8,3],
  roof:['Грядка на крыше',50,6,6]
};
const subjects = {
  search:['Поиск припасов','Полевые записки','Каждый уровень снижает расход сил при обыске на 1.'],
  repair:['Ремесло','Справочник ремонтника','Каждый уровень экономит 1 ед. основного материала в чертежах.'],
  firstAid:['Первая помощь','Справочник фельдшера','Каждый уровень добавляет 10 здоровья при использовании аптечки.'],
  weather:['Выживание в холоде','Памятка о переохлаждении','Каждый уровень даёт 5 тепла при отдыхе.'],
  farming:['Садоводство','Календарь посадок','Каждый уровень сокращает рост на 1 действие и добавляет 1 ед. еды к урожаю.'],
  sailing:['Навигация','Лоция затопленного квартала','Каждый уровень снижает расход сил на вылазку на 2.'],
  people:['Переговоры','Заметки о взаимопомощи','Каждый уровень экономит 1 ед. припасов при обмене.'],
  echo:['Шёпот башни','Дневник слушателя дождя','Каждый уровень смягчает потери состояния от сильных событий на 15%.']
};
const rarities = [
  ['Обычные',['search','weather']],
  ['Редкие',['repair','firstAid','people']],
  ['Эпические',['farming']],
  ['Легендарные',['sailing']],
  ['Мистические',['echo']]
];
function subjectFor(floor,room){
  const early=['search','repair','firstAid','weather','repair','people','weather'];
  if(floor<21)return early[(floor-1+room*3)%early.length];
  if(floor<31)return floor%2?'farming':early[(floor+room)%early.length];
  if(floor<46)return floor%3===0?'sailing':floor%3===1?'farming':early[(floor+room)%early.length];
  return 'echo';
}
const bookOffers = [
  {known:['firstAid','weather'],reward:{medicine:1,water:2}},
  {known:['repair','search'],reward:{battery:1,wire:2}},
  {known:['farming','weather'],reward:{seed:2,food:2}},
  {known:['sailing','people'],reward:{bottle:2,wood:2}}
];
const hideouts = [
  {floor:5,readiness:80,knowledge:8,loot:{food:6,water:7,medicine:4},books:{firstAid:3,weather:2}},
  {floor:10,readiness:91,knowledge:11,loot:{scrap:10,wire:6,battery:4},books:{repair:3,search:3}},
  {floor:15,readiness:87,knowledge:15,loot:{seed:8,food:9,filter:4},books:{farming:4,weather:3}},
  {floor:20,readiness:102,knowledge:18,loot:{wood:12,bottle:7,water:6},books:{sailing:4,people:4}}
];
const shelfCost={wood:3,cloth:1};
const records = {
  1:['Последний сухой день','Из записной книжки дворника: «Я отмечал дни дождя на дверном косяке. На втором году кончилось место».'],
  10:['Река и насосы','Акт затопления: «После остановки насосов река пошла через нижние кварталы. Дежурный связывался с домами до последнего».'],
  20:['Свет в окне','Антон записал на обороте чертежа частоту дорожной службы. Она совпадает с каналом, на котором ночью слышно короткие позывные.'],
  30:['Карта крыш','Кто-то начертил путь между башнями. Красным карандашом отмечены квартиры, из которых по вечерам ещё подают сигналы.'],
  40:['Посевной фонд','На коробке с семенами написано: «Раздать поровну. Один урожай едим, второй — отдаём соседнему дому».'],
  50:['Ответный огонь','На крыше остался журнал наблюдений. Раз в трое суток на водонапорной станции мигает прожектор. Последняя запись сделана вчера.']
};
const endings = {
  people:['Вывести соседей','Спасатели идут от башни к башне по твоей карте. Люди, с которыми ты делился припасами и книгами, встречают катера у лестницы.'],
  archive:['Сохранить архив','На катер грузят сухие ящики с записями и учебниками. На берегу появится библиотека, где выжившие смогут заново освоить ремёсла.'],
  garden:['Спасти семена','С первой лодкой уходят семена с крыши. Через несколько месяцев на сухом берегу появятся грядки, а твоя башня станет первым пунктом обмена урожаем.']
};
const dailyEvents = [
  {weight:46,name:'Тихий день',description:'Только дождь за окнами.'},
  {weight:10,name:'Сухой угол',description:'На лестнице нашлась пачка сухой ткани.',loot:{cloth:1}},
  {weight:9,name:'Запас воды',description:'Сосед оставил бутылку у двери.',loot:{water:1}},
  {weight:8,name:'Сквозняк',description:'Из разбитого окна потянуло холодом. Тепло −5.',stats:{heat:-5}},
  {weight:7,name:'Шум в трубах',description:'Ночь выдалась беспокойной. Силы −6.',stats:{energy:-6}},
  {weight:6,name:'Общий ужин',description:'Жильцы поделились едой. Еда +2, здоровье +8.',loot:{food:2},stats:{health:8}},
  {weight:5,name:'Авария на стояке',description:'Пролилась часть воды. Вода −2, тепло −12.',loot:{water:-2},stats:{heat:-12}},
  {weight:4,name:'Штормовой фронт',description:'Силы −20, тепло −30, здоровье −15. До конца суток каждое действие отнимает ещё 2 тепла.',stats:{energy:-20,heat:-30,health:-15},cold:2},
  {weight:3,name:'Вода в квартире',description:'Часть припасов в рюкзаке испорчена. Еда −4, доски −4, вода −2, силы −15.',loot:{food:-4,wood:-4,water:-2},stats:{energy:-15}},
  {weight:2,name:'Сброс гуманитарного груза',description:'На крышу упал ящик. Еда +7, вода +6, аптечки +2, батареи +2.',loot:{food:7,water:6,medicine:2,battery:2}}
];
const start = () => ({floor:1,highest:1,turn:0,energy:100,thirst:100,heat:100,health:100,
  loot:{water:3,food:3,wood:0,scrap:0,cloth:0,wire:0,battery:0,filter:0,seed:0,bottle:0,medicine:0},
  rooms:{},built:{},trips:{},shops:{},trades:{},plots:{},books:{},skills:{},read:{},sold:{},learned:{},hideouts:{},lastRaid:{},storage:{},daily:{day:0,id:0},recovered:0,records:{},harvests:{},library:false,signal:false,ending:null});
const storageKey='rainfall50-v1';
const zoneAt=floor=>zones[floor===50?5:Math.floor((floor-1)/10)];
function load(){
  try {
    const baseline=start();
    const saved=JSON.parse(localStorage.getItem(storageKey));
    if(!saved)return baseline;
    const progress={...baseline,...saved,loot:{...baseline.loot,...saved.loot}};
    if(!saved.books||!saved.records){
      for(const [room,count] of Object.entries(progress.rooms)){
        if(!count)continue;
        const [floor,index]=room.split('-').map(Number);
        if(!saved.records&&records[floor])progress.records[floor]=true;
        if(!saved.books&&zoneAt(floor)[4][index]==='Квартира'){
          const id=subjectFor(floor,index);
          progress.books[id]=(progress.books[id]||0)+1;
        }
      }
    }
    return progress;
  } catch { return start(); }
}
let state=load(), tab='tower', message='', bookTrader=0, storageFloor=1, transferCount=1;
const cap=n=>Math.max(0,Math.min(100,n));
const res=k=>resources[k][1];
const credit=(k,n)=>state.loot[k]+=n;
const day=()=>1+Math.floor(state.turn/24);
const zone=()=>zoneAt(state.floor);
const key=i=>state.floor+'-'+i;
const used=i=>state.rooms[key(i)]||0;
const floorDone=()=>[0,1,2].some(i=>used(i)===3);
const canPay=cost=>Object.entries(cost).every(([k,n])=>state.loot[k]>=n);
const skill=id=>state.skills[id]||0;
const searchCost=()=>4-skill('search');
const sailCost=()=>15-skill('sailing')*2;
function discount(cost,level){
  const [item]=Object.keys(cost);
  return {...cost,[item]:Math.max(1,cost[item]-level)};
}
function beginDay(){
  let roll=Math.random()*100;
  const id=dailyEvents.findIndex(event=>{
    roll-=event.weight;
    return roll<0;
  });
  const event=dailyEvents[id];
  state.daily={day:day(),id};
  for(const [item,change] of Object.entries(event.loot||{}))state.loot[item]=Math.max(0,state.loot[item]+change);
  for(const [stat,change] of Object.entries(event.stats||{})){
    const adjusted=change<0&&event.weight<=4?Math.ceil(change*(1-0.15*skill('echo'))):change;
    state[stat]=cap(state[stat]+adjusted);
  }
  if(id)message+=(message?' ':'')+'День '+day()+'. '+event.name+'. '+event.description;
}
function tick(energy,thirst,heat){
  state.turn++;
  if(state.turn%24===0)beginDay();
  state.energy=cap(state.energy-energy);
  state.thirst=cap(state.thirst-thirst);
  state.heat=cap(state.heat-heat-(state.daily.day===day()?(dailyEvents[state.daily.id].cold||0):0));
  if(!state.thirst || !state.heat) state.health=cap(state.health-8);
  if(state.turn%12===0){
    const production=[['purifier','water'],['solar','battery']];
    for(const [upgrade,item] of production) if(state.built[upgrade]) credit(item,1);
  }
  if(!state.health){
    state.energy=45;state.thirst=40;state.heat=45;state.health=35;
    for(const item of ['food','water']) state.loot[item]=Math.max(0,state.loot[item]-1);
    state.floor=1;
    message+=' Герой потерял сознание и очнулся в укрытии.';
  }
}
function searchRoom(i){
  if(used(i)>=3 || state.energy<searchCost())return;
  const count=used(i);
  const options=zone()[3];
  const item=options[(state.floor-1+i*2+count)%options.length];
  const amount=count===2?3:1+(state.floor+i)%2;
  credit(item,amount);
  state.rooms[key(i)]=count+1;
  message='Найдено: '+res(item)+' ×'+amount+'.';
  if(count===0 && zone()[4][i]==='Квартира'){
    const subject=subjectFor(state.floor,i);
    state.books[subject]=(state.books[subject]||0)+1;
    message+=' Книга: «'+subjects[subject][1]+'».';
  }
  if(records[state.floor] && !state.records[state.floor]){
    state.records[state.floor]=true;
    message+=' В дневник добавлена запись «'+records[state.floor][0]+'».';
  }
  tick(searchCost(),2,1);
}
function climb(){
  if(state.floor>=50 || !floorDone() || state.energy<3)return;
  state.floor++;
  state.highest=Math.max(state.highest,state.floor);
  message='Открыт этаж '+state.floor+'.';
  tick(3,1,1);
}
function recover(){
  const knowledge=raidKnowledge();
  if(!knowledge || state.recovered===day())return;
  state.recovered=day();
  const water=1+Math.floor((skill('search')+skill('weather'))/2);
  const food=1+skill('farming');
  credit('water',water);
  credit('food',food);
  state.energy=cap(state.energy+8+skill('search')*3);
  state.health=cap(state.health+5+skill('firstAid')*4);
  message='Знания помогли найти питьё и еду. '+materials({water,food})+'. Силы и здоровье восстановлены частично.';
  tick(0,0,0);
}
function rest(){
  const sunny=state.floor===1&&state.built.sun;
  state.energy=cap(state.energy+(state.built.bed?55:36)+(sunny?14:0));
  state.heat=cap(state.heat+(state.built.heater?34:16)+5*skill('weather')+(sunny?28:0));
  state.thirst=cap(state.thirst+(state.thirst<20?12:0));
  state.health=cap(state.health+(state.built.bed?18:9)+(sunny?12:0));
  message=sunny?'Отдых в сухой квартире под искусственным солнцем.':'Пауза у тёплой лестничной площадки.';
  tick(0,0,0);
}
function consume(item){
  if(!state.loot[item])return;
  credit(item,-1);
  if(item==='water')state.thirst=cap(state.thirst+38);
  if(item==='food')state.energy=cap(state.energy+32);
  if(item==='medicine')state.health=cap(state.health+50+10*skill('firstAid'));
  message='Использовано: '+res(item)+'.';
}
const canBuild=id=>id!=='sun'||(raidKnowledge()>=14&&skill('repair')>=3&&skill('farming')>=2&&state.built.solar);
function craft(id){
  const [,name,,baseCost]=recipes[id];
  const cost=discount(baseCost,skill('repair'));
  if(state.built[id]||!canBuild(id)||!canPay(cost))return;
  for(const [k,n] of Object.entries(cost))credit(k,-n);
  state.built[id]=true;
  if(id==='sun' && state.plots.flat)state.plots.flat.ready=Math.max(state.turn,state.plots.flat.ready-2);
  message=id==='sun'?'В квартире включилось искусственное солнце.':'Готово: '+name+'.';
}
function sail(i){
  if(!state.built.raft || state.highest<15+i*10 || state.energy<sailCost() || state.trips[i]===day())return;
  state.trips[i]=day();
  for(const [k,n] of Object.entries(trips[i][2]))credit(k,n);
  message='Вылазка завершена. Припасы в рюкзаке.';
  tick(sailCost(),10,8);
}
function scavenge(i){
  if(day()>30 || state.shops[i] || state.energy<12)return;
  const [name,,loot]=shops[i];
  for(const [item,n] of Object.entries(loot))credit(item,n);
  state.shops[i]=true;
  message=name+' обыскан. Найдено: '+materials(loot)+'.';
  tick(12,6,5);
}
function barter(i){
  const [,,baseCost,loot,floor]=traders[i];
  const cost=discount(baseCost,skill('people'));
  if(raidTruce(i) || state.highest<floor || state.trades[i]===day() || !canPay(cost))return;
  for(const [item,n] of Object.entries(cost))credit(item,-n);
  for(const [item,n] of Object.entries(loot))credit(item,n);
  state.trades[i]=day();
  message='Обмен состоялся. Получено: '+materials(loot)+'.';
}
function plant(id){
  const [,floor,growth]=plots[id];
  if(!state.built.garden || state.highest<floor || state.plots[id] || !canPay({seed:1,water:1}))return;
  credit('seed',-1);credit('water',-1);
  state.plots[id]={ready:state.turn+Math.max(1,growth-skill('farming')-(id==='flat'&&state.built.sun?2:0)),watered:false};
  message='Семена посажены.';
}
function tend(id){
  const plot=state.plots[id];
  if(!plot || plot.watered || plot.ready<=state.turn || !state.loot.water)return;
  credit('water',-1);
  plot.watered=true;
  plot.ready=Math.max(state.turn,plot.ready-3);
  message='Грядка полита. Урожай созреет раньше.';
}
function harvest(id){
  const plot=state.plots[id];
  if(!plot || plot.ready>state.turn)return;
  const food=plots[id][3]+(plot.watered?2:0)+skill('farming')+(id==='flat'&&state.built.sun?3:0);
  credit('food',food);credit('seed',1);
  delete state.plots[id];
  state.harvests[id]=(state.harvests[id]||0)+1;
  message='Собран урожай: еда ×'+food+' и семена ×1.';
}
function buildLibrary(){
  if(state.library || !canPay(shelfCost))return;
  for(const [item,n] of Object.entries(shelfCost))credit(item,-n);
  state.library=true;
  message='В квартире готова полка для книг.';
}
const readCount=id=>Object.prototype.hasOwnProperty.call(state.read,id)?state.read[id]:skill(id);
const staged=(type,id)=>Object.values(state.storage).reduce((sum,stock)=>sum+(stock[type]?.[id]||0),0);
const unreadCount=id=>(state.books[id]||0)-readCount(id)-staged('unread',id);
const sellable=id=>readCount(id)-(state.sold[id]||0)-staged('read',id);
const knows=(i,id)=>bookOffers[i].known.includes(id)||(state.learned[i]||[]).includes(id);
function study(id){
  const count=readCount(id);
  if(!state.library || unreadCount(id)<1)return;
  state.read[id]=count+1;
  state.skills[id]=Math.min(3,count+1);
  message=count<3?subjects[id][0]+' · уровень '+skill(id)+'. Навык уже действует.':'Экземпляр прочитан. Его можно обменять.';
  tick(0,0,0);
}
function sellBook(id){
  const i=bookTrader;
  if(raidTruce(i) || state.highest<traders[i][4] || sellable(id)<1 || knows(i,id))return;
  state.sold[id]=(state.sold[id]||0)+1;
  state.learned[i]=[...(state.learned[i]||[]),id];
  const cache=raidCache(i);
  cache.books[id]=(cache.books[id]||0)+1;
  const {reward}=bookOffers[i];
  for(const [item,n] of Object.entries(reward))credit(item,n);
  message='Книга передана. Получено: '+materials(reward)+'. Навык сохранён.';
}
const raidTruce=i=>Boolean(state.lastRaid[i] && day()-state.lastRaid[i]<2);
const raidReadiness=()=>Math.round((state.energy+state.health+state.heat)/3);
const raidKnowledge=()=>Object.values(state.skills).reduce((sum,level)=>sum+level,0);
const opponentKnowledge=i=>hideouts[i].knowledge+(state.learned[i]||[]).length;
const raidScore=(readiness,knowledge)=>readiness+3*knowledge;
function raidCache(i){
  if(!state.hideouts[i]){
    const {loot,books}=hideouts[i];
    state.hideouts[i]={loot:{...loot},books:{...books}};
  }
  return state.hideouts[i];
}
function raidTotal(cache){
  return [...Object.values(cache.loot),...Object.values(cache.books)].reduce((sum,n)=>sum+n,0);
}
function raidAvailable(i,cache){
  return state.highest>=hideouts[i].floor && state.energy>=25 && state.health>=25
    && !raidTruce(i) && raidTotal(cache)>0;
}
function raid(i){
  const cache=raidCache(i);
  if(!raidAvailable(i,cache))return;
  state.lastRaid[i]=day();
  const rival=hideouts[i];
  if(raidScore(raidReadiness(),raidKnowledge())<raidScore(rival.readiness,opponentKnowledge(i))){
    state.health=cap(state.health-22);
    message='Рейд сорвался. Добычи нет. Потеряно 22 здоровья и 24 силы.';
    tick(24,4,3);
    return;
  }
  const lines=Object.entries(cache.loot).map(([id,count])=>({inventory:cache.loot,id,count,book:false}));
  for(const [id,count] of Object.entries(cache.books))lines.push({inventory:cache.books,id,count,book:true});
  for(const line of lines)line.quantity=Math.floor(line.count*0.7);
  let remaining=Math.round(raidTotal(cache)*0.7)-lines.reduce((sum,line)=>sum+line.quantity,0);
  lines.sort((a,b)=>(b.count*7%10)-(a.count*7%10));
  for(const line of lines){
    if(remaining===0)break;
    if(line.quantity<line.count){line.quantity++;remaining--;}
  }
  const reward=[];
  for(const {inventory,id,quantity,book} of lines){
    if(!quantity)continue;
    inventory[id]-=quantity;
    if(book)state.books[id]=(state.books[id]||0)+quantity;
    else credit(id,quantity);
    reward.push((book?'Книга «'+subjects[id][1]+'»':res(id))+' ×'+quantity);
  }
  message='Рейд удался. Добыча: '+reward.join(', ')+'.';
  tick(12,4,3);
}
const picture=(art,label,title,description)=>`<header class="hero"><img src="art/${art}.webp" alt=""><span class="weather-layer ${art==='sunroom'?'sunlight':'rainfall'}" aria-hidden="true"></span><div><div class="eyebrow">${label}</div><h1>${title}</h1><p>${description}</p></div></header>`;
const sceneHeader=(art,title,tag)=>`<div class="scene-head"><img src="art/${art}.webp" alt="" loading="lazy"><h2>${title}</h2><span class="hint">${tag}</span></div>`;
const header=(title,tag)=>`<div class="head"><h2>${title}</h2><span class="hint">${tag}</span></div>`;
const button=(handler,label,disabled=false,style='action')=>`<button class="${style}" data-action="${handler}" ${disabled?'disabled':''}>${label}</button>`;
const row=(icon,title,detail,action='')=>`<div class="row"><span class="icon" aria-hidden="true">${icon}</span><div class="info"><b>${title}</b><small>${detail}</small></div>${action}</div>`;
const materials=cost=>Object.entries(cost).map(([k,n])=>res(k)+' '+n).join(' · ');
function endingOpen(id){
  if(!state.signal)return false;
  if(id==='archive')return raidKnowledge()>=10&&Object.keys(state.records).length>=4;
  if(id==='garden')return Boolean(state.harvests.flat && state.harvests.roof);
  return true;
}
function endStory(id){
  if(state.ending || !endingOpen(id))return;
  state.ending=id;
  message=endings[id][0]+'. Финал записан в дневник.';
}
function journal(){
  const pages=Object.entries(records).filter(([floor])=>state.records[floor]);
  const goals={
    people:'Передай сигнал на крыше.',
    archive:'Передай сигнал, найди 4 записи и освой 10 уровней знаний.',
    garden:'Передай сигнал и собери урожай в квартире и на крыше.'
  };
  return picture('city','ИСТОРИЯ БАШНИ','Дневник','Записи жильцов о десяти годах дождя и о том, что осталось после наводнения.')
    +'<div class="controls">'+button('returnTower','К башне',false,'secondary')+'</div>'
    +header('Записи',pages.length+' / '+Object.keys(records).length)
    +'<div class="list">'+(pages.length?pages.map(([floor,[title,text]])=>row('▤',title,'Этаж '+floor+' · '+text)).join(''):'<div class="goal">Осмотри первую квартиру, чтобы начать дневник.</div>')+'</div>'
    +header('Последний сигнал',state.ending?'ФИНАЛ ЗАПИСАН':'КРЫША БАШНИ')
    +(state.ending?row('◈',...endings[state.ending]):'<div class="list">'+Object.keys(endings).map(id=>row('◈',endings[id][0],goals[id],button('ending:'+id,'Выбрать',!endingOpen(id)))).join('')+'</div>');
}
function tower(){
  const [name,description,art,,rooms]=zone();
  const lit=state.floor===1&&state.built.sun;
  const goal=state.ending?'Финал записан в дневник. Башню можно исследовать дальше.':state.signal?'Сигнал принят. Реши в дневнике, что отправится на спасательных лодках первым.':state.highest===50?'Собери радиомаяк и передай сигнал с крыши.': 'Обыщи любую комнату трижды, чтобы открыть следующий этаж.';
  const numbers=rooms.map((room,i)=>room==='Квартира'?room+' '+(state.floor*3-2+i):room);
  const options=Array.from({length:state.highest},(_,i)=>`<option ${i+1===state.floor?'selected':''} value="${i+1}">Этаж ${i+1}</option>`).reverse().join('');
  const event=dailyEvents[state.daily.day===day()?state.daily.id:0];
  return picture(lit?'sunroom':art,'БАШНЯ 01 / ДЕНЬ '+day(),state.floor===50?'Крыша':'Этаж '+state.floor+' · '+(lit?'Дом под солнцем':name),lit?'Листья тянутся к свету. Здесь можно отдохнуть и согреться.':description)
    +`<div class="day-event ${event.weight<=4?'major':''}"><b>${event.name}</b> · ${event.description}</div><div class="goal">${goal}</div>`+header('Помещения',Math.round(state.highest/50*100)+'% БАШНИ')
    +'<div class="list">'+numbers.map((room,i)=>row(['▥','▤','◫'][i],room,used(i)===3?'Всё обыскано':`Поиск ${used(i)}/3 · ${searchCost()} сил${!used(i)&&rooms[i]==='Квартира'?' · есть книга':''}`,button('search:'+i,used(i)===3?'Пусто':'Обыскать',used(i)===3||state.energy<searchCost()))).join('')+'</div>'
    +'<div class="controls">'+button('rest','Отдохнуть',false,'secondary')
    +(state.floor===50?button('signal',state.signal?'Сигнал принят':'Передать сигнал',!state.built.radio||state.signal,'primary'):button('climb','Подняться ↑',!floorDone()||state.energy<3,'primary'))+'</div>'
    +'<div class="controls">'+button('library','Библиотека',false,'secondary')+button('journal','Дневник',false,'secondary')+'</div>'
    +`<select class="floors" id="floors" aria-label="Открытые этажи">${options}</select>`;
}
function workshop(){
  return picture('workshop','УКРЫТИЕ','Мастерская','Собирай снаряжение из найденных припасов.')
    +header('Чертежи',Object.keys(state.built).length+' / '+Object.keys(recipes).length)
    +'<div class="list">'+Object.entries(recipes).map(([id,[icon,name,detail,baseCost]])=>{
      const cost=discount(baseCost,skill('repair'));
      const locked=id==='sun'&&!canBuild(id);
      const requirements=locked?' Нужно: 14 уровней знаний, ремесло 3, садоводство 2 и ветрогенератор.':'';
      return row(icon,name,detail+requirements+' '+(state.built[id]?'':materials(cost)),button('craft:'+id,state.built[id]?'Готово':'Собрать',state.built[id]||locked||!canPay(cost)));
    }).join('')+'</div>'+garden();
}
function library(){
  const books=Object.keys(subjects).reduce((total,id)=>total+unreadCount(id)+sellable(id),0);
  return picture(state.built.sun?'sunroom':'library','КВАРТИРА ГЕРОЯ','Библиотека','Собирай книги в квартирах. Прочитанное сразу помогает выживать.')
    +'<div class="controls">'+button('returnTower','Вернуться к башне',false,'secondary')+'</div>'
    +(!state.library?row('▤','Книжная полка',materials(shelfCost),button('buildLibrary','Собрать',!canPay(shelfCost))):'')
    +header('Знания',raidKnowledge()+' УРОВНЕЙ · КНИГ '+books)
    +row('✚','Восстановиться своими силами','Раз в сутки знания помогают найти воду и еду и вернуть немного сил и здоровья.',button('recover','Восстановиться',!raidKnowledge()||state.recovered===day()))
    +rarities.map(([name,ids],tier)=>header(name,'')+`<div class="list rarity rarity-${tier}">`+ids.map(id=>{
      const [subject,title,detail]=subjects[id];
      const level=skill(id);
      const unread=unreadCount(id);
      return row('▤',subject,'«'+title+'» · К чтению: '+unread+' · Для обмена: '+sellable(id)+' · Уровень: '+level+'/3. '+detail,button('study:'+id,unread?'Читать':level?'Прочитано':'Нет книги',!state.library||!unread));
    }).join('')+'</div>').join('');
}
function garden(){
  return header('Садоводство','ЕДА И СЕМЕНА')+'<div class="list">'+Object.entries(plots).map(([id,[name,floor,,food]])=>{
    const plot=state.plots[id];
    const remaining=plot ? Math.max(0,plot.ready-state.turn) : 0;
    if(plot && !remaining)return row('🌱',name,'Урожай созрел.',button('harvest:'+id,'Собрать'));
    if(plot)return row('🌱',name,'До урожая действий: '+remaining,button('tend:'+id,plot.watered?'Полито':'Полить',plot.watered||!state.loot.water));
    const available=state.highest>=floor && state.built.garden;
    const detail=state.highest<floor?'Откроется на этаже '+floor:!state.built.garden?'Сначала собери грядку.':'Семена 1 · Вода 1 · Урожай: еда '+food;
    return row('🌱',name+(id==='flat'&&state.built.sun?' · искусственное солнце':''),detail,button('plant:'+id,'Посадить',!available||!canPay({seed:1,water:1})));
  }).join('')+'</div>';
}
function trade(){
  return picture('workshop','СОСЕДИ','Обмен','Деньги потеряли ценность. Жильцы обменивают припасы и каждый день приносят новые запасы.')
    +header('Жители','ОБМЕН ПРИПАСАМИ РАЗ В ДЕНЬ')
    +'<div class="list">'+traders.map(([name,speech,baseCost,loot,floor],i)=>{
      const cost=discount(baseCost,skill('people'));
      const detail=state.highest<floor?'Встретится с этажа '+floor:speech+' Отдать: '+materials(cost)+'. Получить: '+materials(loot)+'.';
      const traded=state.trades[i]===day();
      const blocked=raidTruce(i);
      return row(['✚','ϟ','🌱','≈'][i],name,blocked?'После рейда житель держит дверь закрытой два дня.':detail,button('barter:'+i,traded?'Обменяли':'Обменять',blocked||state.highest<floor||traded||!canPay(cost)));
    }).join('')+'</div>'+bookTrade();
}
function bookTrade(){
  const options=traders.map(([name,,,,floor],i)=>state.highest>=floor?`<option value="${i}" ${i===bookTrader?'selected':''}>${name}</option>`:'').join('');
  const inventory=Object.keys(subjects).filter(id=>readCount(id)>0);
  const offer=materials(bookOffers[bookTrader].reward);
  const blocked=raidTruce(bookTrader);
  return header('Обмен книг','ТОЛЬКО ПРОЧИТАННЫЕ')
    +`<select class="floors" id="book-trader" aria-label="Читатель для обмена">${options}</select>`
    +'<div class="goal">За новую для себя тему житель отдаст: '+offer+'. После обмена он запомнит тему.</div>'
    +(blocked?'<div class="goal">Житель отказывается от обмена после рейда.</div>':'')
    +(inventory.length?'<div class="list">'+inventory.map(id=>{
      const known=knows(bookTrader,id);
      const copies=sellable(id);
      return row('▤',subjects[id][0],known?'Житель уже знает эту тему.':'Прочитанных экземпляров в наличии: '+copies,button('sellBook:'+id,known?'Знакомо':'Отдать',blocked||known||!copies));
    }).join('')+'</div>':'<div class="goal">Прочитай книгу в домашней библиотеке, чтобы предложить её жителю.</div>');
}
function backpack(){
  return picture('garden','СНАРЯЖЕНИЕ','Рюкзак','Запасы, которые удалось спасти из башни.')
    + '<div class="controls">'+button('warehouse','Склады по этажам',false,'secondary')+'</div>'
    +header('Припасы','ВСЕГО '+Object.values(state.loot).reduce((a,b)=>a+b,0))
    +'<div class="list">'+Object.entries(resources).map(([id,[icon,name]])=>row(icon,name,'В запасе: '+state.loot[id],['food','water','medicine'].includes(id)?button('use:'+id,{food:'Поесть',water:'Выпить',medicine:'Лечиться'}[id],!state.loot[id]):'')).join('')+'</div>';
}
function map(){
  return picture('city','ЗАТОПЛЕННЫЙ ГОРОД','Карта',day()<=30?'На десятый год дождя река вышла из берегов. Пока дворы проходимы, проверь магазины.':'Дворы ушли под воду. До соседних крыш можно добраться на плоту.')
    + sceneHeader('market','Магазины',day()<=30?'ДО ЗАТОПЛЕНИЯ '+(31-day())+' ДН.':'УЛИЦЫ ЗАТОПЛЕНЫ')
    +'<div class="list">'+shops.map(([name,detail,loot],i)=>{
      const searched=state.shops[i];
      return row('▣',name,searched?'Припасы уже забрали.':day()>30?'Магазин ушёл под воду.':detail+' '+materials(loot)+' · 12 сил',button('shop:'+i,searched?'Пусто':'Обыскать',searched||day()>30||state.energy<12));
    }).join('')+'</div>'
    + header('Вылазки',state.built.raft?'ПЛОТ ГОТОВ':'НУЖЕН ПЛОТ')
    +'<div class="list">'+trips.map(([name,detail,reward],i)=>{
      const floor=15+i*10;
      const taken=state.trips[i]===day();
      return row('⌖',name,detail+' '+(state.highest<floor?'Откроется с этажа '+floor+'.':materials(reward)),button('sail:'+i,taken?'Сегодня всё':'Отплыть',taken||!state.built.raft||state.highest<floor||state.energy<sailCost()));
    }).join('')+'</div>'+raids();
}
function raids(){
  return sceneHeader('hideout','Рейды','ВЫЛАЗКИ В УКРЫТИЯ')
    +'<div class="goal">Твоя готовность: '+raidReadiness()+' · Знания: '+raidKnowledge()+'. Каждая единица знаний даёт 3 очка к готовности при сравнении. Успех приносит около 70% запасов. После рейда житель два дня отказывается от обмена.</div>'
    +'<div class="list">'+hideouts.map((target,i)=>{
      const unlocked=state.highest>=target.floor;
      const cache=state.hideouts[i]||target;
      const books=Object.values(cache.books).reduce((sum,n)=>sum+n,0);
      const goods=Object.values(cache.loot).reduce((sum,n)=>sum+n,0);
      const rival=traders[i][0].split(',')[0];
      const detail=unlocked?'Готовность: '+target.readiness+' · Знания: '+opponentKnowledge(i)+' · Припасы: '+goods+' · Книги: '+books+'.':'Откроется с этажа '+target.floor+'.';
      return row('▥','Укрытие · '+rival,detail,button('raid:'+i,raidTruce(i)?'Закрыто':'Начать рейд',!raidAvailable(i,cache)));
    }).join('')+'</div>';
}
function carried(type,id){
  if(type==='loot')return state.loot[id];
  return type==='read'?sellable(id):unreadCount(id);
}
const storageTypes={loot:resources,unread:subjects,read:subjects};
function transfer(type,id,deposit,requested){
  const oldCache=state.storage[storageFloor];
  const stock=oldCache?.[type]?.[id]||0;
  const quantity=Math.min(requested,deposit?carried(type,id):stock);
  if(quantity<1)return 0;
  const cache=oldCache||{loot:{},unread:{},read:{}};
  state.storage[storageFloor]=cache;
  const shelf=cache[type];
  const next=stock+(deposit?quantity:-quantity);
  if(next)shelf[id]=next;
  else delete shelf[id];
  if(type==='loot')credit(id,deposit?-quantity:quantity);
  if(!Object.values(cache).some(items=>Object.keys(items).length))delete state.storage[storageFloor];
  return quantity;
}
function storageTransfer(argument){
  const [direction,type,id]=argument.split('/');
  transferCount=Math.max(1,Math.floor(Number(document.querySelector('#transfer-count').value)||1));
  const deposit=direction==='put';
  const moved=transfer(type,id,deposit,transferCount);
  message=(deposit?'Оставлено на складе: ':'Взято со склада: ')+moved+'.';
}
function moveAll(deposit){
  let moved=0;
  for(const [type,items] of Object.entries(storageTypes)){
    for(const id of Object.keys(items))moved+=transfer(type,id,deposit,Infinity);
  }
  message=(deposit?'Оставлено на складе: ':'Взято со склада: ')+moved+' предметов.';
}
function warehouse(){
  const options=Array.from({length:state.highest},(_,i)=>{
    const level=i+1;
    return `<option value="${level}" ${level===storageFloor?'selected':''}>Этаж ${level}${state.storage[level]?' · есть запасы':''}</option>`;
  }).join('');
  const cache=state.storage[storageFloor];
  const sections=Object.entries(storageTypes).map(([type,items])=>{
    return Object.entries(items).map(([id,info])=>{
      const have=carried(type,id);
      const stored=(cache && cache[type][id])||0;
      if(!have&&!stored)return '';
      const title=type==='loot'?info[1]:info[1]+' · '+(type==='read'?'прочитана':'не прочитана');
      const icon=type==='loot'?info[0]:'▤';
      const actions='<div class="storage-actions">'
        +button('transfer:put/'+type+'/'+id,'Положить',!have)
        +button('transfer:take/'+type+'/'+id,'Взять',!stored)+'</div>';
      return row(icon,title,'С собой: '+have+' · На этаже: '+stored,actions);
    }).join('');
  }).join('');
  return picture('hall','ХРАНЕНИЕ','Склад','Оставляй ресурсы и книги на любом открытом этаже. Вместимость склада и рюкзака не ограничена.')
    +'<div class="controls">'+button('returnBag','К рюкзаку',false,'secondary')+'</div>'
    +`<select class="floors" id="storage-floor" aria-label="Этаж склада">${options}</select>`
    +'<div class="controls">'+button('putAll','Оставить всё',!Object.entries(storageTypes).some(([type,items])=>Object.keys(items).some(id=>carried(type,id)>0)),'secondary')
    +button('takeAll','Забрать всё',!cache,'secondary')+'</div>'
    +`<label class="transfer-label">Количество за перенос <input id="transfer-count" type="number" min="1" step="1" inputmode="numeric" value="${transferCount}"></label>`
    +'<div class="list">'+(sections||'<div class="goal">На складе и в рюкзаке пусто.</div>')+'</div>';
}
const views={tower,craft:workshop,bag:backpack,trade,map,library,warehouse,journal};
function render(){
  document.querySelector('#stats').innerHTML=[['Силы','energy'],['Гидратация','thirst'],['Тепло','heat'],['Здоровье','health']].map(([name,id])=>`<div class="stat"><label>${name}</label><strong>${state[id]}%</strong><div class="bar"><span style="width:${state[id]}%"></span></div></div>`).join('');
  const focused=document.activeElement && document.activeElement.dataset.action;
  document.querySelector('#view').innerHTML=views[tab]();
  if(focused){
    const next=document.querySelector(`[data-action="${focused}"]`);
    if(next)next.focus({preventScroll:true});
  }
  const notice=document.querySelector('#notice');
  notice.textContent=message;
  if(message && typeof notice.animate==='function' && !matchMedia('(prefers-reduced-motion: reduce)').matches){
    notice.getAnimations().forEach(animation=>animation.cancel());
    notice.animate([{opacity:0,bottom:'56px'},{opacity:1}],{duration:190,easing:'ease-out'});
  }
  for(const control of document.querySelectorAll('[data-tab]')){
    control.classList.toggle('active',control.dataset.tab===(['library','journal'].includes(tab)?'tower':tab==='warehouse'?'bag':tab));
    if(control.dataset.tab===(['library','journal'].includes(tab)?'tower':tab==='warehouse'?'bag':tab))control.setAttribute('aria-current','page');
    else control.removeAttribute('aria-current');
  }
}
function save(){try{localStorage.setItem(storageKey,JSON.stringify(state));}catch{}}
document.addEventListener('click',event=>{
  const control=event.target.closest('button');
  if(!control||control.disabled)return;
  if(control.dataset.tab){window.GameSound.play('tab');tab=control.dataset.tab;message='';render();window.scrollTo(0,0);return;}
  if(!control.dataset.action)return;
  const [action,arg]=control.dataset.action.split(':');
  message='';
  const panels={journal:'journal',library:'library',returnTower:'tower',warehouse:'warehouse',returnBag:'bag'};
  if(panels[action]){
    if(action==='warehouse')storageFloor=state.floor;
    tab=panels[action];window.GameSound.play('tab');render();window.scrollTo(0,0);return;
  }
  ({ending:()=>endStory(arg),recover,transfer:()=>storageTransfer(arg),putAll:()=>moveAll(true),takeAll:()=>moveAll(false),buildLibrary,study:()=>study(arg),sellBook:()=>sellBook(arg),raid:()=>raid(Number(arg)),search:()=>searchRoom(Number(arg)),climb,rest,craft:()=>craft(arg),use:()=>consume(arg),sail:()=>sail(Number(arg)),shop:()=>scavenge(Number(arg)),barter:()=>barter(Number(arg)),plant:()=>plant(arg),tend:()=>tend(arg),harvest:()=>harvest(arg),signal:()=>{
    if(state.floor===50 && state.built.radio){state.signal=true;message='Сигнал принят. На горизонте зажёгся ответный огонь.';}
  }})[action]();
  window.GameSound.play(action,message);
  save();render();
});
document.addEventListener('change',event=>{
  if(event.target.id==='storage-floor'){
    transferCount=Math.max(1,Math.floor(Number(document.querySelector('#transfer-count').value)||1));
    storageFloor=Number(event.target.value);message='';render();return;
  }
  if(event.target.id==='book-trader'){
    bookTrader=Number(event.target.value);message='';render();return;
  }
  if(event.target.id!=='floors')return;
  state.floor=Number(event.target.value);message='';save();render();
});
if(!state.daily.day){beginDay();save();}
render();
