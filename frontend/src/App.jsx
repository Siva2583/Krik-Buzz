import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api, websocketUrl } from './api.js';

const MATCH = 'demo';
const tokenKey = 'krikbuzz.token';
const userKey = 'krikbuzz.user';
const safeJson = (key) => { try { return JSON.parse(sessionStorage.getItem(key) || 'null'); } catch { return null; } };

export default function App() {
  const [token, setToken] = useState(() => sessionStorage.getItem(tokenKey) || '');
  const [user, setUser] = useState(() => safeJson(userKey));
  const [match, setMatch] = useState(null);
  const [balls, setBalls] = useState([]);
  const [leaderboard, setLeaderboard] = useState([]);
  const [chat, setChat] = useState([]);
  const [connection, setConnection] = useState('connecting');
  const [notice, setNotice] = useState('');
  const [chatText, setChatText] = useState('');
  const [bucket, setBucket] = useState('0-5');
  const [askText, setAskText] = useState('');
  const [askAnswer, setAskAnswer] = useState('');
  const [busy, setBusy] = useState(false);
  const [loaded, setLoaded] = useState(false);
  const [predictedKey, setPredictedKey] = useState(() => sessionStorage.getItem('krikbuzz.prediction') || '');
  const lastSeqRef = useRef(0);
  const [authMode, setAuthMode] = useState('login');
  const [auth, setAuth] = useState({ name: '', email: '', password: '' });

  const refresh = useCallback(async () => {
    try {
      const [m, b, l, c] = await Promise.all([
        api(`/api/matches/${MATCH}`), api(`/api/matches/${MATCH}/balls?since=0`),
        api(`/api/matches/${MATCH}/leaderboard`), api(`/api/matches/${MATCH}/chat`)
      ]);
      setMatch(m); setBalls(old => { const merged = new Map(old.map(ball => [ball.seq, ball])); for (const ball of (b.balls || [])) { const previous = merged.get(ball.seq); merged.set(ball.seq, { ...previous, ...ball, commentary: ball.commentary ?? previous?.commentary }); } return [...merged.values()].sort((a,b) => a.seq-b.seq); }); lastSeqRef.current = Math.max(lastSeqRef.current, (b.balls || []).reduce((max, ball) => Math.max(max, ball.seq), 0)); setLeaderboard(l.entries || []); setChat(old => { const merged = new Map(old.map(message => [message.id, message])); for (const message of (c.messages || [])) merged.set(message.id, message); return [...merged.values()].sort((a,b) => new Date(a.createdAt)-new Date(b.createdAt)).slice(-50); }); setLoaded(true);
    } catch (e) { setNotice(e.message); setLoaded(true); }
  }, []);

  useEffect(() => { refresh(); const id = setInterval(refresh, 5000); return () => clearInterval(id); }, [refresh]);
  useEffect(() => {
    let disposed = false; let timer; let socket; let retryMs = 1000;
    const connect = () => {
      if (disposed) return;
      setConnection('connecting');
      socket = new WebSocket(websocketUrl(MATCH, lastSeqRef.current));
      socket.onopen = () => { if (disposed) return; retryMs = 1000; setConnection('live'); refresh(); };
      socket.onmessage = (event) => {
        try {
          const msg = JSON.parse(event.data);
          if (msg.type === 'ball') {
            if (!Number.isInteger(msg.seq) || msg.seq <= lastSeqRef.current) return;
            lastSeqRef.current = msg.seq;
            setBalls(old => old.some(b => b.seq === msg.seq) ? old : [...old, msg.ball].sort((a, b) => a.seq - b.seq));
          }
          if (msg.type === 'commentary') setBalls(old => old.map(b => b.seq === msg.seq ? { ...b, commentary: msg.commentary } : b));
          if (msg.type === 'leaderboard') setLeaderboard(msg.entries || []);
          if (msg.type === 'chat') setChat(old => [...old.filter(m => m.id !== msg.message.id), msg.message].slice(-50));
        } catch { /* Ignore malformed frames; reconnect replay and HTTP refresh resynchronize persisted state. */ }
      };
      socket.onclose = () => {
        if (disposed) return; setConnection('reconnecting');
        timer = setTimeout(connect, retryMs); retryMs = Math.min(retryMs * 2, 30000);
      };
      socket.onerror = () => socket.close();
    };
    connect();
    return () => { disposed = true; clearTimeout(timer); if (socket && socket.readyState < WebSocket.CLOSING) socket.close(); };
  }, [refresh]);

  const currentOver = useMemo(() => {
    const last = balls[balls.length - 1];
    if (!last) return { cycle: 1, innings: 1, over: 0 };
    const currentInnings = balls.filter(b => b.cycle === last.cycle && b.innings === last.innings);
    const ended = currentInnings.filter(b => b.isLegal).length >= 120 || currentInnings.filter(b => b.isWicket).length >= 10;
    if (ended) return last.innings === 1
      ? { cycle: last.cycle, innings: 2, over: 0 }
      : { cycle: last.cycle + 1, innings: 1, over: 0 };
    const nextOver = last.overNo + 1;
    return nextOver >= 20
      ? (last.innings === 1 ? { cycle: last.cycle, innings: 2, over: 0 } : { cycle: last.cycle + 1, innings: 1, over: 0 })
      : { cycle: last.cycle, innings: last.innings, over: nextOver };
  }, [balls]);

  async function authenticate(e) {
    e.preventDefault(); setBusy(true); setNotice('');
    try {
      const route = authMode === 'login' ? 'login' : 'signup';
      const body = authMode === 'login' ? { email: auth.email, password: auth.password } : auth;
      const result = await api(`/api/auth/${route}`, { method: 'POST', body: JSON.stringify(body) });
      sessionStorage.setItem(tokenKey, result.token); sessionStorage.setItem(userKey, JSON.stringify(result.user));
      setToken(result.token); setUser(result.user); setAuth({ name: '', email: '', password: '' }); setNotice(`Welcome, ${result.user.name}!`);
    } catch (e2) { setNotice(e2.message); } finally { setBusy(false); }
  }
  function logout() { sessionStorage.removeItem(tokenKey); sessionStorage.removeItem(userKey); sessionStorage.removeItem('krikbuzz.prediction'); setPredictedKey(''); setToken(''); setUser(null); setNotice('Signed out.'); }
  async function sendChat(e) {
    e.preventDefault(); if (!token) return setNotice('Sign in to chat.');
    try { const sent = await api(`/api/matches/${MATCH}/chat`, { method: 'POST', token, body: JSON.stringify({ text: chatText }) }); setChat(old => [...old.filter(m => m.id !== sent.id), sent].slice(-50)); setChatText(''); setNotice('Message sent.'); }
    catch (e2) { setNotice(e2.message); }
  }
  async function submitPrediction(e) {
    e.preventDefault(); if (!token) return setNotice('Sign in to predict.');
    try { const p = await api(`/api/matches/${MATCH}/predictions`, { method: 'POST', token, body: JSON.stringify({ innings: currentOver.innings, over: currentOver.over, bucket }) }); const lockKey = `${user.id}:${p.cycle}:${p.innings}:${p.over}`; setPredictedKey(lockKey); sessionStorage.setItem('krikbuzz.prediction', lockKey); setNotice(`Prediction locked for innings ${p.innings}, over ${p.over + 1}.`); }
    catch (e2) { setNotice(e2.message); }
  }
  async function askMatch(e) {
    e.preventDefault(); setAskAnswer('Thinking…');
    try { const result = await api(`/api/matches/${MATCH}/ask`, { method: 'POST', body: JSON.stringify({ question: askText }) }); setAskAnswer(result.answer); }
    catch (e2) { setAskAnswer(e2.message); }
  }
  async function simulate() {
    try { await api(`/api/matches/${MATCH}/simulate`, { method: 'POST', token, body: JSON.stringify({ count: 1 }) }); setNotice('Delivery simulated.'); }
    catch (e) { setNotice(e.message); }
  }

  const score = match?.score || { runs: 0, wickets: 0, overs: '0.0', runRate: 0, innings: [] };
  const latest = [...balls].reverse().slice(0, 9);
  const activePredictionKey = `${user?.id || 'guest'}:${currentOver.cycle}:${currentOver.innings}:${currentOver.over}`;
  const predictionLocked = predictedKey === activePredictionKey;

  return <div className="app-shell">
    <header className="topbar"><a className="brand" href="#top" aria-label="KrikBuzz home"><span className="brand-mark">K</span><span>KRIK<span className="brand-accent">BUZZ</span><small>LIVE CRICKET CENTRE</small></span></a><nav className="primary-nav" aria-label="Page sections"><a href="#score">Match</a><a href="#feed">Ball by ball</a><a href="#fans">Fan zone</a></nav><div className="top-actions"><span className={`live-pill ${connection === 'live' ? '' : 'muted'}`}><i /> {connection === 'live' ? 'LIVE' : connection.toUpperCase()}</span>{user ? <div className="user-chip"><span className="avatar">{user.name?.[0]?.toUpperCase()}</span><span>{user.name}<small>{user.role}</small></span><button className="ghost small" onClick={logout}>Sign out</button></div> : <a className="nav-signin" href="#account">Sign in</a>}</div></header>
    <main id="top" className="page">
      {connection !== 'live' && <div className="reconnecting-banner">{connection === 'connecting' ? 'Connecting to live match…' : 'Connection interrupted. Reconnecting and replaying missed balls…'}</div>}
      <section className="hero-row"><div><div className="eyebrow"><span className="pulse"/> MATCH CENTRE <span className="dot-sep">•</span> {match?.status || 'LOADING'}</div><h1>India <span className="versus">vs</span> Australia</h1><p className="subhead">Demo Match <span className="dot-sep">•</span> Cycle 1 <span className="dot-sep">•</span> A live fan experience</p></div>{user?.role === 'ADMIN' && <button className="button button-lime" onClick={simulate}>＋ Simulate ball</button>}</section>
      {notice && <div className="notice" role="status"><span>{notice}</span><button aria-label="Dismiss message" onClick={() => setNotice('')}>×</button></div>}
      <section className="score-card" id="score" aria-label="Live match score"><div className="score-main"><div className="score-label">INDIA <span className="batting">BATTING</span></div><div className="score-number" aria-live="polite" aria-atomic="true">{score.runs}<span>/{score.wickets}</span></div><div className="score-meta">Overs <b>{score.overs}</b><span>Run rate <b>{Number(score.runRate).toFixed(2)}</b></span></div></div><div className="score-divider"/><div className="score-side"><div className="match-state"><span className="live-pill"><i/> LIVE FEED</span><span className="score-note">Auto-updates every 3 sec</span></div><div className="innings-grid">{(score.innings || []).slice(0,2).map(i => <div className="innings-box" key={i.innings}><span>INNINGS {i.innings}</span><b>{i.runs}/{i.wickets}</b><small>{Math.floor(i.legalBalls/6)}.{i.legalBalls%6} overs</small></div>)}</div></div><div className="score-watermark">K</div></section>
      <div className="content-grid">
        <section className="panel feed-panel" id="feed"><div className="panel-head"><div><span className="panel-kicker">BALL BY BALL</span><h2>Live feed</h2></div><span className="count-tag">{balls.length} deliveries</span></div><div className="feed-list">{!loaded ? <div className="empty-state">Loading live feed…</div> : latest.length ? latest.map(ball => <article className="feed-item" key={ball.seq}><div className="feed-over">{ball.innings}.{ball.overNo + 1}<small>{ball.legalBallNo ? ` · ${ball.legalBallNo}` : ' · extra'}</small></div><div className="feed-body"><div className="feed-topline"><span className="player-name">{ball.batter}</span><span className="feed-sep">to</span><span className="player-name">{ball.bowler}</span>{ball.isWicket && <span className="event-tag wicket">WICKET</span>}{ball.extraType && <span className="event-tag">{ball.extraType.replace('_',' ')}</span>}</div><p>{ball.commentary || (ball.runsBat === 4 ? 'FOUR!' : ball.runsBat === 6 ? 'SIX!' : `${ball.runsBat + ball.extraRuns} run${ball.runsBat + ball.extraRuns === 1 ? '' : 's'} off the delivery`)}</p><small className="seq-label">SEQ {ball.seq}</small></div><div className={`run-badge ${ball.isWicket ? 'out' : ''}`}>{ball.isWicket ? 'W' : ball.runsBat + ball.extraRuns}</div></article>) : <div className="empty-state">Waiting for the first delivery…</div>}</div></section>
        <aside className="right-column">
          <section className="panel account-panel" id="account">{user ? <><div className="panel-head"><div><span className="panel-kicker">YOUR FAN ACCOUNT</span><h2>Welcome, {user.name.split(' ')[0]}</h2></div><span className="profile-icon">{user.role === 'ADMIN' ? '★' : '✦'}</span></div><p className="muted-copy">Your account is ready. Make a prediction before the next over begins.</p></> : <><div className="panel-head"><div><span className="panel-kicker">JOIN THE CROWD</span><h2>{authMode === 'login' ? 'Welcome back' : 'Create account'}</h2></div><span className="profile-icon">✦</span></div><div className="auth-tabs"><button className={authMode==='login'?'selected':''} onClick={()=>setAuthMode('login')}>Sign in</button><button className={authMode==='signup'?'selected':''} onClick={()=>setAuthMode('signup')}>Sign up</button></div><form className="stack-form" onSubmit={authenticate}>{authMode==='signup'&&<input aria-label="Your name" placeholder="Your name" required maxLength="100" value={auth.name} onChange={e=>setAuth({...auth,name:e.target.value})}/>}<input aria-label="Email address" type="email" placeholder="Email address" required value={auth.email} onChange={e=>setAuth({...auth,email:e.target.value})}/><input aria-label="Password" type="password" placeholder="Password (8+ characters)" required minLength="8" value={auth.password} onChange={e=>setAuth({...auth,password:e.target.value})}/><button className="button button-lime full" disabled={busy}>{busy?'Please wait…':authMode==='login'?'Sign in →':'Create fan account →'}</button></form></>}</section>
          <section className="panel prediction-panel"><div className="panel-head"><div><span className="panel-kicker">FAN PREDICTION</span><h2>Call the over</h2></div><span className="prediction-icon">↗</span></div><p className="muted-copy">Predict total runs in the upcoming over. One locked pick per over.</p><div className="over-target">INNINGS {currentOver.innings}<b>OVER {currentOver.over+1}</b></div><form onSubmit={submitPrediction}><div className="bucket-row">{['0-5','6-10','11+'].map(b=><button type="button" key={b} className={`bucket ${bucket===b?'active':''}`} onClick={()=>setBucket(b)}>{b}<small>{b==='0-5'?'SAFE':b==='6-10'?'SOLID':'BIG'}</small></button>)}</div><button className="button button-outline full" disabled={!token||predictionLocked}>{predictionLocked?'Prediction locked ✓':!token?'Sign in to predict':'Lock prediction'}</button>{predictionLocked&&<p className="locked-note" role="status">Your pick is locked for this over. Your points will appear after it completes.</p>}</form></section>
          <section className="panel leaderboard-panel"><div className="panel-head"><div><span className="panel-kicker">FAN LEAGUE</span><h2>Leaderboard</h2></div><span className="trophy">♛</span></div>{leaderboard.length ? leaderboard.slice(0,5).map((entry,index)=><div className="leader-row" key={entry.userId}><span className={`rank ${index===0?'gold':''}`}>{String(index+1).padStart(2,'0')}</span><span className="leader-avatar">{entry.name?.[0]?.toUpperCase()}</span><span className="leader-name">{entry.name}</span><b>{entry.points}<small> pts</small></b></div>) : <div className="empty-small">{loaded?'Leaderboard points appear after an over completes.':'Loading leaderboard…'}</div>}</section>
        </aside>
      </div>
      <div className="lower-grid">
        <section className="panel chat-panel" id="fans"><div className="panel-head"><div><span className="panel-kicker">FAN ZONE</span><h2>Match chat</h2></div><span className="count-tag">{chat.length} recent</span></div><div className="chat-list">{chat.length ? chat.slice(-8).map(m=><div className="chat-line" key={m.id}><span className="chat-avatar">{m.name?.[0]?.toUpperCase()}</span><div><b>{m.name}</b><p>{m.text}</p></div></div>) : <div className="empty-state">{loaded?'Be the first to cheer on the team.':'Loading recent chat…'}</div>}</div><form className="chat-form" onSubmit={sendChat}><input aria-label="Chat message" value={chatText} maxLength="300" onChange={e=>setChatText(e.target.value)} placeholder={token?'Send a message to the fans…':'Sign in to join the chat'} disabled={!token}/><button className="send-button" disabled={!token||!chatText.trim()}>Send ↗</button></form><small className="fine-print">Community guidelines apply · 5 messages per 10 seconds</small></section>
        <section className="panel ask-panel"><div className="panel-head"><div><span className="panel-kicker">ASK THE MATCH · AI</span><h2>Curious about the numbers?</h2></div><span className="ai-spark">✳</span></div><p className="muted-copy">Ask about match facts and stats. Answers are grounded in the live score data.</p><div className="suggestions"><button onClick={()=>setAskText('Who is the top scorer?')}>Top scorer?</button><button onClick={()=>setAskText('Who is the best bowler?')}>Best bowler?</button><button onClick={()=>setAskText('What is the current score?')}>Current score?</button><button onClick={()=>setAskText('What over is now?')}>Current over?</button><button onClick={()=>setAskText('Who is the current player?')}>Current players?</button><button onClick={()=>setAskText('How many runs in the current over?')}>Runs this over?</button><button onClick={()=>setAskText('How many wickets?')}>Wickets?</button><button onClick={()=>setAskText('How many sixes?')}>Sixes?</button><button onClick={()=>setAskText('How many extras?')}>Extras?</button><button onClick={()=>setAskText('Give the innings totals.')}>Innings totals?</button><button onClick={()=>setAskText('What happened on the last ball?')}>Last ball?</button></div><form className="ask-form" onSubmit={askMatch}><input aria-label="Ask the match question" value={askText} maxLength="300" onChange={e=>setAskText(e.target.value)} placeholder="Ask a match question…"/><button className="send-button" disabled={!askText.trim()}>Ask ↗</button></form>{askAnswer&&<div className="answer-box"><span>AI MATCH ANSWER</span><p>{askAnswer}</p></div>}<small className="fine-print">Only answers supported by recorded match facts are returned.</small></section>
      </div>
      <footer><span className="footer-brand">KRIKBUZZ LIVE</span><span>Built for the fans, one ball at a time.</span><span className="connection-foot">● {connection === 'live' ? 'Connected live' : 'Reconnecting'}</span></footer>
    </main>
  </div>;
}
