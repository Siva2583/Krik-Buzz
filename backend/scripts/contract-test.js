'use strict';
const base=(process.env.BASE_URL||'http://localhost:8080').replace(/\/$/,'');
const adminEmail=process.env.ADMIN_EMAIL;const adminPassword=process.env.ADMIN_PASSWORD;
if(!adminEmail||!adminPassword){console.error('Set ADMIN_EMAIL and ADMIN_PASSWORD in the environment for contract tests.');process.exit(2);}
const unique=`contract-${Date.now()}-${Math.floor(Math.random()*1e6)}@example.test`;
async function request(path,{method='GET',token,body}={}){
 const response=await fetch(base+path,{method,headers:{...(token?{Authorization:`Bearer ${token}`}:{ } ),...(body?{'Content-Type':'application/json'}:{})},...(body?{body:JSON.stringify(body)}:{})});
 let data={};try{data=await response.json();}catch{}return {status:response.status,data};
}
function expect(name,result,status){if(result.status!==status)throw new Error(`${name}: expected HTTP ${status}, got ${result.status} ${JSON.stringify(result.data)}`);console.log(`PASS ${name}: ${status}`);}
function assertOk(condition,message){if(!condition)throw new Error(message);}
(async()=>{
 expect('health contract',await request('/api/health'),200);
 const match=await request('/api/matches/demo');expect('public match detail',match,200);assertOk(match.data.score&&'runs'in match.data.score,'match detail missing score');
 const balls=await request('/api/matches/demo/balls?since=0');expect('public ball cursor',balls,200);assertOk(Array.isArray(balls.data.balls),'balls response missing array');
 const signup=await request('/api/auth/signup',{method:'POST',body:{email:unique,password:'ContractPass123!',name:'Contract Fan'}});expect('signup',signup,200);assertOk(signup.data.token,'signup did not return token');
 expect('duplicate signup',await request('/api/auth/signup',{method:'POST',body:{email:unique,password:'ContractPass123!',name:'Dup'}}),409);
 expect('invalid signup input',await request('/api/auth/signup',{method:'POST',body:{email:'bad',password:'x',name:''}}),400);
 expect('bad credentials',await request('/api/auth/login',{method:'POST',body:{email:unique,password:'wrong-password'}}),401);
 expect('simulate without token',await request('/api/matches/demo/simulate',{method:'POST',body:{count:1}}),401);
 expect('fan forbidden from simulate',await request('/api/matches/demo/simulate',{method:'POST',token:signup.data.token,body:{count:1}}),403);
 const admin=await request('/api/auth/login',{method:'POST',body:{email:adminEmail,password:adminPassword}});expect('admin login',admin,200);
 expect('admin simulate',await request('/api/matches/demo/simulate',{method:'POST',token:admin.data.token,body:{count:1}}),200);
 expect('prediction without token',await request('/api/matches/demo/predictions',{method:'POST',body:{innings:1,over:0,bucket:'0-5'}}),401);
 expect('invalid prediction bucket',await request('/api/matches/demo/predictions',{method:'POST',token:signup.data.token,body:{innings:1,over:0,bucket:'6-11'}}),400);
 const current=await request('/api/matches/demo/balls?since=0');const all=current.data.balls||[];let innings=1,over=0;
 if(all.length){const last=all[all.length-1];innings=last.innings;over=last.overNo+(last.legalBallNo>=6?1:0);
  const currentInnings=all.filter(b=>b.cycle===last.cycle&&b.innings===last.innings);const legal=currentInnings.filter(b=>b.isLegal).length;const wickets=currentInnings.filter(b=>b.isWicket).length;
  if(legal>=120||wickets>=10){innings=last.innings===1?2:1;over=0;}if(over>=20){innings=innings===1?2:1;over=0;}}
 const prediction=await request('/api/matches/demo/predictions',{method:'POST',token:signup.data.token,body:{innings,over,bucket:'0-5'}});
 expect('prediction accepted for upcoming over',prediction,200);
 expect('duplicate/locked prediction',await request('/api/matches/demo/predictions',{method:'POST',token:signup.data.token,body:{innings,over,bucket:'6-10'}}),409);
 expect('public leaderboard',await request('/api/matches/demo/leaderboard'),200);
 expect('abusive blocklist message',await request('/api/matches/demo/chat',{method:'POST',token:signup.data.token,body:{text:'kill yourself'}}),422);
 expect('unauthenticated chat post',await request('/api/matches/demo/chat',{method:'POST',body:{text:'hello'}}),401);
 const rateFan=await request('/api/auth/signup',{method:'POST',body:{email:`rate-${Date.now()}@example.test`,password:'ContractPass123!',name:'Rate Test'}});expect('rate-test signup',rateFan,200);
 const spam=await Promise.all(Array.from({length:6},(_,i)=>request('/api/matches/demo/chat',{method:'POST',token:rateFan.data.token,body:{text:`Cheer ${i} for India`}})));
 const tooMany=spam.filter(r=>r.status===429).length;assertOk(tooMany===1,`expected one 429 among six quick chat posts, got ${tooMany}; statuses ${spam.map(x=>x.status)}`);console.log('PASS 5-per-10-second chat limit: sixth quick post is 429');
 expect('public chat history',await request('/api/matches/demo/chat'),200);
 const ask=await request('/api/matches/demo/ask',{method:'POST',body:{question:'Who will win?'}});expect('ask endpoint refusal response',ask,200);assertOk(typeof ask.data.answer==='string'&&ask.data.answer.toLowerCase().includes("can't answer"),'out-of-scope ask was not safely refused');
 console.log(`Contract checks passed against ${base}. These tests create users and demo deliveries/chat in the target database.`);
})().catch(e=>{console.error(`CONTRACT TEST FAILED: ${e.message}`);process.exit(1);});
