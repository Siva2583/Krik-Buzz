'use strict';
const WebSocket = require('ws');
const http = require('http');
const https = require('https');
const base = process.env.BASE_URL || 'http://localhost:8080';
const matchId = process.env.MATCH_ID || 'demo';
const clientsN = Number(process.env.CLIENTS || 50);
const thresholdMs = Number(process.env.MAX_LATENCY_MS || 1000);
const wsBase = base.replace(/^http:/, 'ws:').replace(/^https:/, 'wss:');
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));
function connect(since) {
  return new Promise((resolve,reject)=>{
    const ws = new WebSocket(`${wsBase}/ws?matchId=${encodeURIComponent(matchId)}&since=${since}`);
    const state={ws,seqs:[],latencies:[],errors:[]};
    const timer=setTimeout(()=>reject(new Error('WebSocket connection timeout')),10000);
    ws.once('open',()=>{clearTimeout(timer);resolve(state);});
    ws.on('message',raw=>{
      try{
        const data=JSON.parse(raw.toString());
        if(data.type!=='ball'||!Number.isInteger(data.seq))throw new Error('Unexpected frame shape');
        const prev=state.seqs[state.seqs.length-1];
        if(prev!==undefined && data.seq!==prev+1)state.errors.push(`sequence gap/order ${prev} -> ${data.seq}`);
        state.seqs.push(data.seq);
        const created=Date.parse(data.ball?.createdAt);
        if(Number.isFinite(created))state.latencies.push(Date.now()-created);
      }catch(e){state.errors.push(e.message);}
    });
    ws.on('error',e=>state.errors.push(e.message));
  });
}
function getBalls(){
  return new Promise((resolve,reject)=>{
    const u=new URL(`/api/matches/${encodeURIComponent(matchId)}/balls?since=0`,base);
    const lib=u.protocol==='https:'?https:http;
    lib.get(u,res=>{let body='';res.setEncoding('utf8');res.on('data',d=>body+=d);res.on('end',()=>{try{resolve(JSON.parse(body).balls||[]);}catch(e){reject(e);}});}).on('error',reject);
  });
}
(async()=>{
  if(!Number.isInteger(clientsN)||clientsN<1||clientsN>200)throw new Error('CLIENTS must be 1..200');
  const clients=await Promise.all(Array.from({length:clientsN},()=>connect(0)));
  console.log(`Connected ${clients.length} WebSocket clients; waiting for initial feed...`);
  const deadline=Date.now()+30000;
  while(Date.now()<deadline && clients.some(c=>c.seqs.length<2))await delay(250);
  if(clients.some(c=>c.seqs.length<2))throw new Error('Not every client received two balls within 30 seconds');
  const reference=clients[0].seqs;
  for(const c of clients){if(c.errors.length)throw new Error(c.errors.join('; '));if(c.seqs.length<2)throw new Error('Client did not receive feed');if(c.seqs.join(',')!==reference.join(','))throw new Error('Clients did not receive identical ordered ball sequences');}
  const first=reference[0],last=reference[reference.length-1];
  if(last-first+1!==reference.length)throw new Error('Reference client sequence is not gap-free');
  if(!clients.every(c=>c.seqs.includes(first)&&c.seqs.includes(last)))throw new Error('Clients did not all receive the same observed sequence range');
  const medians=clients.flatMap(c=>c.latencies).filter(Number.isFinite);
  const maxLatency=medians.length?Math.max(...medians):null;
  console.log(`All clients received sequence range ${first}..${last}; max measured DB-createdAt-to-receive latency=${maxLatency===null?'unavailable':maxLatency+'ms'}`);
  if(maxLatency!==null&&maxLatency>thresholdMs)throw new Error(`Latency exceeded ${thresholdMs}ms`);
  const disconnected=clients.slice(0,Math.floor(clients.length/2));
  const cursors=disconnected.map(c=>c.seqs[c.seqs.length-1]);
  for(const c of disconnected)c.ws.terminate();
  await delay(4000); // ensure at least one scheduled delivery lands while disconnected
  const stored=await getBalls();
  const target=stored.length?stored[stored.length-1].seq:0;
  const reconnects=await Promise.all(cursors.map(cursor=>connect(cursor)));
  const targetDeadline=Date.now()+20000;
  while(Date.now()<targetDeadline && reconnects.some(c=>!c.seqs.includes(target)))await delay(250);
  for(let i=0;i<reconnects.length;i++) {
    const c=reconnects[i], cursor=cursors[i];
    if(c.errors.length)throw new Error(c.errors.join('; '));
    const expected=Array.from({length:Math.max(0,target-cursor)},(_,j)=>cursor+j+1);
    if(c.seqs.slice(0,expected.length).join(',')!==expected.join(','))throw new Error(`Reconnect replay gap: expected ${expected.join(',')}, got ${c.seqs.join(',')}`);
  }
  if(stored.length){const seqs=stored.map(b=>b.seq);for(let i=1;i<seqs.length;i++)if(seqs[i]!==seqs[i-1]+1)throw new Error('Persisted sequence has a gap');}
  console.log(`Reconnect replay through seq ${target} passed for ${reconnects.length} clients; persisted feed contains ${stored.length} balls.`);
  for(const c of clients)c.ws.close();for(const c of reconnects)c.ws.close();
  process.exit(0);
})().catch(e=>{console.error(`FAIL: ${e.message}`);process.exit(1);});
