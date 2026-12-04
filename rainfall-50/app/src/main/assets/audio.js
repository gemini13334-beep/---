'use strict';

window.GameSound=(()=>{
  const AudioEngine=window.AudioContext||window.webkitAudioContext;
  const settingKey='rainfall50-sound';
  const cues={
    tab:[[340,.07,0]], search:[[430,.07,0],[640,.12,.06]], climb:[[260,.09,0],[370,.12,.09]],
    rest:[[270,.25,0],[340,.23,.10],[430,.25,.15]], craft:[[330,.14,0],[495,.17,.09],[660,.26,.18]],
    barter:[[450,.10,0],[550,.12,.08]], study:[[390,.12,0],[520,.18,.10],[780,.22,.20]],
    plant:[[330,.12,0],[440,.19,.11]], tend:[[770,.08,0],[535,.18,.08]], harvest:[[392,.16,0],[523,.18,.10],[659,.25,.20]],
    sail:[[240,.22,0],[360,.27,.15]], raid:[[230,.13,0],[345,.19,.11],[460,.26,.24]],
    failure:[[200,.19,0],[150,.26,.13]], storm:[[100,.30,0],[145,.35,.21]],
    signal:[[262,.30,0],[392,.30,.11],[523,.48,.23]], sun:[[262,.36,0],[330,.38,.09],[392,.45,.19],[523,.55,.30]]
  };
  const aliases={sellBook:'barter',buildLibrary:'craft',recover:'rest',shop:'search',takeAll:'search',putAll:'barter',transfer:'barter',ending:'signal',use:'rest'};
  let active=true, engine, output, status;
  try{active=localStorage.getItem(settingKey)!=='off';}catch{}
  function wire(){
    if(engine || !AudioEngine)return;
    engine=new AudioEngine();
    output=engine.createGain();
    output.connect(engine.destination);
    const buffer=engine.createBuffer(1,engine.sampleRate*4,engine.sampleRate);
    const samples=buffer.getChannelData(0);
    let wash=0;
    for(let i=0;i<samples.length;i++){
      wash=wash*.86+(Math.random()*2-1)*.14;
      const edge=Math.min(1,i/600,(samples.length-1-i)/600);
      samples[i]=wash*edge;
    }
    const rain=engine.createBufferSource();
    const filter=engine.createBiquadFilter();
    const volume=engine.createGain();
    rain.buffer=buffer;rain.loop=true;
    filter.type='lowpass';filter.frequency.value=950;
    volume.gain.value=.22;
    rain.connect(filter).connect(volume).connect(output);
    rain.start();
  }
  function setVolume(){
    if(output)output.gain.setTargetAtTime(active&&!document.hidden?1:0,engine.currentTime,.09);
  }
  function play(action,message=''){
    if(!active||!AudioEngine||document.hidden)return;
    try{
      wire();
      engine.resume().catch(()=>{});
      setVolume();
      const name=message.includes('Штормовой фронт')?'storm':message.includes('Рейд сорвался')?'failure':message.includes('включилось искусственное солнце')?'sun':aliases[action]||action;
      const tones=cues[name]||cues.tab;
      const start=engine.currentTime;
      for(const [frequency,duration,delay] of tones){
        const oscillator=engine.createOscillator();
        const envelope=engine.createGain();
        const begins=start+delay;
        oscillator.type=name==='failure'?'triangle':'sine';
        oscillator.frequency.setValueAtTime(frequency,begins);
        envelope.gain.setValueAtTime(.001,begins);
        envelope.gain.exponentialRampToValueAtTime(.065,begins+.025);
        envelope.gain.exponentialRampToValueAtTime(.001,begins+duration);
        oscillator.connect(envelope).connect(output);
        oscillator.start(begins);oscillator.stop(begins+duration+.01);
      }
    }catch{}
  }
  function display(){
    status.textContent=active?'♫':'⊘';
    status.setAttribute('aria-label',active?'Выключить звук':'Включить звук');
    status.setAttribute('aria-pressed',String(active));
  }
  status=document.querySelector('#sound-toggle');
  if(status){
    status.hidden=!AudioEngine;
    display();
    status.addEventListener('click',()=>{
      active=!active;
      try{localStorage.setItem(settingKey,active?'on':'off');}catch{}
      display();
      if(active)play('tab');
      else setVolume();
    });
  }
  document.addEventListener('visibilitychange',setVolume);
  return {play};
})();
