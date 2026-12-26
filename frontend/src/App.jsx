import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api, websocketUrl } from './api.js';
import Scoreboard from './components/Scoreboard.jsx';
import InningsSummary from './components/InningsSummary.jsx';
import { upcomingPredictionOver, mergeOrderedBalls } from './lib/live-data.js';

const MATCH = 'demo';
const tokenKey = 'krikbuzz.token';
const userKey = 'krikbuzz.user';
const safeJson = (key) => { try { return JSON.parse(sessionStorage.getItem(key) || 'null'); } catch { return null; } };
const readOfflineSnapshot = () => { try { return JSON.parse(localStorage.getItem('krikbuzz.offline.snapshot') || 'null'); } catch { return null; } };
const cacheBallFrame = ball => { try { const saved = readOfflineSnapshot() || {}; saved.balls = mergeOrderedBalls(saved.balls || [], [ball]).slice(-120); saved.savedAt = Date.now(); localStorage.setItem('krikbuzz.offline.snapshot', JSON.stringify(saved)); } catch { } };

export default function App() {
  const [initialSnapshot] = useState(readOfflineSnapshot);
  const [token, setToken] = useState(() => sessionStorage.getItem(tokenKey) || '');
  const [user, setUser] = useState(() => safeJson(userKey));
  const [match, setMatch] = useState(() => initialSnapshot?.match || null);
  const [balls, setBalls] = useState(() => initialSnapshot?.balls || []);
  const [leaderboard, setLeaderboard] = useState(() => initialSnapshot?.leaderboard || []);
  const [summaries, setSummaries] = useState(() => initialSnapshot?.summaries || []);
  const [chat, setChat] = useState(() => initialSnapshot?.chat || []);
  const [connection, setConnection] = useState('connecting');
  const [notice, setNotice] = useState('');
  const [chatText, setChatText] = useState('');
  const [bucket, setBucket] = useState('0-5');
  const [askText, setAskText] = useState('');
  const [askAnswer, setAskAnswer] = useState('');
  const [busy, setBusy] = useState(false);
  const [loaded, setLoaded] = useState(() => Boolean(initialSnapshot));
  const [offlineSnapshot, setOfflineSnapshot] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [voiceListening, setVoiceListening] = useState(false);
  const [voiceSupported, setVoiceSupported] = useState(false);
  const [pushEnabled, setPushEnabled] = useState(false);
  const [voiceRead, setVoiceRead] = useState(false);
  const [installPrompt, setInstallPrompt] = useState(null);
  const [predictedKey, setPredictedKey] = useState(() => sessionStorage.getItem('krikbuzz.prediction') || '');
  const lastSeqRef = useRef(Math.max(0, ...(initialSnapshot?.balls || []).map(ball => ball.seq || 0)));
  const [activeTab, setActiveTab] = useState('live');
  const [authMode, setAuthMode] = useState('login');
  const [auth, setAuth] = useState({ name: '', email: '', password: '' });

  const refresh = useCallback(async () => {
    try {
      const cursor = lastSeqRef.current;
      const [m, b, l, c, s] = await Promise.all([
        api(`/api/matches/${MATCH}`), api(`/api/matches/${MATCH}/balls?since=${cursor}`),
        api(`/api/matches/${MATCH}/leaderboard`), api(`/api/matches/${MATCH}/chat`), api(`/api/matches/${MATCH}/summaries`)
      ]);
      const allBalls = b.balls || [];
      const allChat = c.messages || [];
      setMatch(m);
      setBalls(old => mergeOrderedBalls(old, allBalls));
      lastSeqRef.current = Math.max(lastSeqRef.current, allBalls.reduce((max, ball) => Math.max(max, ball.seq), 0));
      setLeaderboard(l.entries || []);
      setSummaries(s.summaries || []);
      setChat(old => { const merged = new Map(old.map(message => [message.id, message])); for (const message of allChat) merged.set(message.id, message); return [...merged.values()].sort((a,b) => new Date(a.createdAt)-new Date(b.createdAt)).slice(-50); });
      const previousSnapshot = readOfflineSnapshot() || initialSnapshot || {};
      const savedBalls = mergeOrderedBalls(previousSnapshot.balls || [], allBalls).slice(-120);
      localStorage.setItem('krikbuzz.offline.snapshot', JSON.stringify({ match: m, balls: savedBalls, leaderboard: l.entries || [], chat: allChat.slice(-30), summaries: s.summaries || [], savedAt: Date.now() }));
      setOfflineSnapshot(false); setLoadError(''); setLoaded(true);
    } catch (e) {
      try {
        const cached = JSON.parse(localStorage.getItem('krikbuzz.offline.snapshot') || 'null');
        if (cached) { setMatch(cached.match); setBalls(cached.balls || []); setLeaderboard(cached.leaderboard || []); setChat(cached.chat || []); setSummaries(cached.summaries || []); lastSeqRef.current = Math.max(0, ...(cached.balls || []).map(ball => ball.seq || 0)); setOfflineSnapshot(true); }
      } catch { setLoadError(e.message); }
      setLoadError(e.message); setLoaded(true);
    }
  }, []);

  useEffect(() => { refresh(); const id = setInterval(refresh, 5000); return () => clearInterval(id); }, [refresh]);
  useEffect(() => {
    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    setVoiceSupported(Boolean(Recognition));
    const promptInstall = event => { event.preventDefault(); setInstallPrompt(event); };
    window.addEventListener('beforeinstallprompt', promptInstall);
    return () => window.removeEventListener('beforeinstallprompt', promptInstall);
  }, []);
  useEffect(() => {
    let disposed = false; let timer; let socket; let retryMs = 1000; let syncing = false; const pendingBalls = new Map();
    const mergeBallFrames = records => {
      setBalls(old => mergeOrderedBalls(old, records));
      lastSeqRef.current = Math.max(lastSeqRef.current, ...records.map(ball => ball.seq || 0));
      records.forEach(cacheBallFrame);
    };
    const catchUp = async () => {
      syncing = true;
      try {
        const replay = await api(`/api/matches/${MATCH}/balls?since=${lastSeqRef.current}`);
        const batch = new Map((replay.balls || []).map(ball => [ball.seq, ball]));
        for (const [seq, ball] of pendingBalls) batch.set(seq, ball);
        mergeBallFrames([...batch.values()]);
      } catch { refresh(); }
      finally { pendingBalls.clear(); syncing = false; }
    };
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
            if (syncing || msg.seq > lastSeqRef.current + 1) {
              pendingBalls.set(msg.seq, msg.ball);
              if (!syncing) catchUp();
              return;
            }
            lastSeqRef.current = msg.seq;
            mergeBallFrames([msg.ball]);
          }
          if (msg.type === 'commentary') setBalls(old => old.map(b => b.seq === msg.seq ? { ...b, commentary: msg.commentary } : b));
          if (msg.type === 'leaderboard') setLeaderboard(msg.entries || []);
          if (msg.type === 'innings_summary') setSummaries(old => [msg.summary, ...old.filter(summary => summary.id !== msg.summary.id)].slice(0, 4));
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

  const currentOver = useMemo(() => upcomingPredictionOver(balls), [balls]);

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
  function startVoiceAsk() {
    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!Recognition) return setNotice('Voice input is not supported in this browser.');
    const recognition = new Recognition();
    recognition.lang = 'en-IN';
    recognition.interimResults = false;
    recognition.maxAlternatives = 1;
    recognition.onstart = () => setVoiceListening(true);
    recognition.onend = () => setVoiceListening(false);
    recognition.onerror = () => { setVoiceListening(false); setNotice('Voice input could not start. Check microphone permission and try again.'); };
    recognition.onresult = event => setAskText(event.results[0][0].transcript.slice(0, 300));
    recognition.start();
  }
  async function togglePush() {
    if (!token) return setNotice('Sign in to enable wicket alerts.');
    if (!('serviceWorker' in navigator) || !('PushManager' in window) || !('Notification' in window)) return setNotice('Push notifications are not supported in this browser.');
    try {
      const registration = await navigator.serviceWorker.ready;
      const existing = await registration.pushManager.getSubscription();
      if (existing && pushEnabled) {
        await api('/api/push/subscriptions', { method: 'DELETE', token, body: JSON.stringify({ endpoint: existing.endpoint }) });
        await existing.unsubscribe(); setPushEnabled(false); setNotice('Wicket alerts turned off.'); return;
      }
      const permission = await Notification.requestPermission();
      if (permission !== 'granted') return setNotice('Notification permission was not granted.');
      const { publicKey } = await api('/api/push/public-key');
      const normalizedKey = publicKey.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(publicKey.length / 4) * 4, '=');
      const applicationServerKey = Uint8Array.from(atob(normalizedKey), character => character.charCodeAt(0));
      const subscription = existing || await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey });
      const encode = value => btoa(String.fromCharCode(...new Uint8Array(value))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
      await api('/api/push/subscriptions', { method: 'POST', token, body: JSON.stringify({ endpoint: subscription.endpoint, p256dh: encode(subscription.getKey('p256dh')), auth: encode(subscription.getKey('auth')), matchId: MATCH }) });
      setPushEnabled(true); setNotice('Wicket alerts are on for this device.');
    } catch (error) { setNotice(error.message); }
  }
  async function installApp() {
    if (!installPrompt) return;
    await installPrompt.prompt();
    setInstallPrompt(null);
  }
  async function askMatch(e) {
    e.preventDefault(); setAskAnswer('Thinking…');
    try {
      const result = await api(`/api/matches/${MATCH}/ask`, { method: 'POST', body: JSON.stringify({ question: askText }) });
      setAskAnswer(result.answer);
      if (voiceRead && 'speechSynthesis' in window) { window.speechSynthesis.cancel(); window.speechSynthesis.speak(new SpeechSynthesisUtterance(result.answer)); }
    } catch (e2) { setAskAnswer(e2.message); }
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
    <header className="topbar"><a className="brand" href="#top" aria-label="KrikBuzz home"><span className="brand-mark">K</span><span>KRIK<span className="brand-accent">BUZZ</span><small>LIVE CRICKET CENTRE</small></span></a><nav className="primary-nav" aria-label="Page sections"><a href="#score">Match</a><a href="#feed">Ball by ball</a><a href="#fans">Fan zone</a></nav><div className="top-actions">{installPrompt&&<button className="install-button" onClick={installApp}>Install</button>}<span className={`live-pill ${connection === 'live' ? '' : 'muted'}`}><i /> {connection === 'live' ? 'LIVE' : connection.toUpperCase()}</span>{user ? <div className="user-chip"><span className="avatar">{user.name?.[0]?.toUpperCase()}</span><span>{user.name}<small>{user.role}</small></span><button className="ghost small" onClick={logout}>Sign out</button></div> : <a className="nav-signin" href="#account">Sign in</a>}</div></header>
    <main id="top" className="page">
      {connection !== 'live' && <div className="reconnecting-banner" role="status">{connection === 'connecting' ? 'Connecting to live match…' : 'Connection interrupted. Reconnecting and replaying missed balls…'}</div>}
      {offlineSnapshot&&<div className="offline-banner" role="status">Offline scorecard · showing saved match data from {new Date(JSON.parse(localStorage.getItem('krikbuzz.offline.snapshot')||'{"savedAt":0}').savedAt||0).toLocaleTimeString()}</div>}
      {loadError&&!offlineSnapshot&&<div className="error-banner" role="alert"><span>Live data is unavailable: {loadError}</span><button onClick={refresh}>Try again</button></div>}
      <section className="hero-row"><div><div className="eyebrow"><span className="pulse"/> MATCH CENTRE <span className="dot-sep">•</span> {match?.status || 'LOADING'}</div><h1>India <span className="versus">vs</span> Australia</h1><p className="subhead">Demo Match <span className="dot-sep">•</span> Cycle 1 <span className="dot-sep">•</span> A live fan experience</p></div>{user?.role === 'ADMIN' && <button className="button button-lime" onClick={simulate}>＋ Simulate ball</button>}</section>
      {notice && <div className="notice" role="status"><span>{notice}</span><button aria-label="Dismiss message" onClick={() => setNotice('')}>×</button></div>}
      <Scoreboard score={score} balls={balls} currentOver={currentOver} loaded={loaded} connection={connection} />
      <nav className="mobile-tabs" aria-label="Match centre sections">{[['live','Live'],['predict','Predict'],['fans','Fans'],['ask','Ask']].map(([id,label])=><button key={id} type="button" aria-pressed={activeTab===id} className={activeTab===id?'active':''} onClick={()=>setActiveTab(id)}>{label}</button>)}</nav>
      <div className="content-grid">
        <section data-mobile-tab="live" data-active={activeTab==='live'} className="panel feed-panel" id="feed"><div className="panel-head"><div><span className="panel-kicker">BALL BY BALL</span><h2>Live feed</h2></div><span className="count-tag">{balls.length} deliveries</span></div><InningsSummary summary={summaries[0]}/><div className="feed-list">{!loaded ? <div className="empty-state">Loading live feed…</div> : latest.length ? latest.map(ball => <article className="feed-item" key={ball.seq}><div className="feed-over">{ball.innings}.{ball.overNo + 1}<small>{ball.legalBallNo ? ` · ${ball.legalBallNo}` : ' · extra'}</small></div><div className="feed-body"><div className="feed-topline"><span className="player-name">{ball.batter}</span><span className="feed-sep">to</span><span className="player-name">{ball.bowler}</span>{ball.isWicket && <span className="event-tag wicket">WICKET</span>}{ball.extraType && <span className="event-tag">{ball.extraType.replace('_',' ')}</span>}</div><p>{ball.commentary || (ball.runsBat === 4 ? 'FOUR!' : ball.runsBat === 6 ? 'SIX!' : `${ball.runsBat + ball.extraRuns} run${ball.runsBat + ball.extraRuns === 1 ? '' : 's'} off the delivery`)}</p><small className="seq-label">SEQ {ball.seq}</small></div><div className={`run-badge ${ball.isWicket ? 'out' : ''}`}>{ball.isWicket ? 'W' : ball.runsBat + ball.extraRuns}</div></article>) : <div className="empty-state">Waiting for the first delivery…</div>}</div></section>
        <aside className="right-column">
          <section data-mobile-tab="predict" data-active={activeTab==='predict'} className="panel account-panel" id="account">{user ? <><div className="panel-head"><div><span className="panel-kicker">YOUR FAN ACCOUNT</span><h2>Welcome, {user.name.split(' ')[0]}</h2></div><span className="profile-icon">{user.role === 'ADMIN' ? '★' : '✦'}</span></div><p className="muted-copy">Your account is ready. Make a prediction before the next over begins.</p><button className="button button-outline full push-toggle" onClick={togglePush}>{pushEnabled?'Turn off wicket alerts':'Enable wicket alerts'}</button></> : <><div className="panel-head"><div><span className="panel-kicker">JOIN THE CROWD</span><h2>{authMode === 'login' ? 'Welcome back' : 'Create account'}</h2></div><span className="profile-icon">✦</span></div><div className="auth-tabs"><button className={authMode==='login'?'selected':''} onClick={()=>setAuthMode('login')}>Sign in</button><button className={authMode==='signup'?'selected':''} onClick={()=>setAuthMode('signup')}>Sign up</button></div><form className="stack-form" onSubmit={authenticate}>{authMode==='signup'&&<input aria-label="Your name" placeholder="Your name" required maxLength="100" value={auth.name} onChange={e=>setAuth({...auth,name:e.target.value})}/>}<input aria-label="Email address" type="email" placeholder="Email address" required value={auth.email} onChange={e=>setAuth({...auth,email:e.target.value})}/><input aria-label="Password" type="password" placeholder="Password (8+ characters)" required minLength="8" value={auth.password} onChange={e=>setAuth({...auth,password:e.target.value})}/><button className="button button-lime full" disabled={busy}>{busy?'Please wait…':authMode==='login'?'Sign in →':'Create fan account →'}</button></form></>}</section>
          <section data-mobile-tab="predict" data-active={activeTab==='predict'} className="panel prediction-panel"><div className="panel-head"><div><span className="panel-kicker">FAN PREDICTION</span><h2>Call the over</h2></div><span className="prediction-icon">↗</span></div><p className="muted-copy">Predict total runs in the upcoming over. One locked pick per over.</p><div className="over-target">INNINGS {currentOver.innings}<b>{currentOver.unavailable?'NO NEXT OVER':'OVER '+(currentOver.over+1)}</b></div><form onSubmit={submitPrediction}><div className="bucket-row">{['0-5','6-10','11+'].map(b=><button type="button" key={b} className={`bucket ${bucket===b?'active':''}`} onClick={()=>setBucket(b)}>{b}<small>{b==='0-5'?'SAFE':b==='6-10'?'SOLID':'BIG'}</small></button>)}</div><button className="button button-outline full" disabled={!token||predictionLocked||currentOver.unavailable}>{predictionLocked?'Prediction locked ✓':currentOver.unavailable?'Innings in progress':!token?'Sign in to predict':'Lock prediction'}</button>{predictionLocked&&<p className="locked-note" role="status">Your pick is locked for this over. Your points will appear after it completes.</p>}</form></section>
          <section data-mobile-tab="predict" data-active={activeTab==='predict'} className="panel leaderboard-panel"><div className="panel-head"><div><span className="panel-kicker">FAN LEAGUE</span><h2>Leaderboard</h2></div><span className="trophy">♛</span></div>{leaderboard.length ? leaderboard.slice(0,5).map((entry,index)=><div className="leader-row" key={entry.userId}><span className={`rank ${index===0?'gold':''}`}>{String(index+1).padStart(2,'0')}</span><span className="leader-avatar">{entry.name?.[0]?.toUpperCase()}</span><span className="leader-name">{entry.name}</span><b>{entry.points}<small> pts</small></b></div>) : <div className="empty-small">{loaded?'Leaderboard points appear after an over completes.':'Loading leaderboard…'}</div>}</section>
        </aside>
      </div>
      <div className="lower-grid">
        <section data-mobile-tab="fans" data-active={activeTab==='fans'} className="panel chat-panel" id="fans"><div className="panel-head"><div><span className="panel-kicker">FAN ZONE</span><h2>Match chat</h2></div><span className="count-tag">{chat.length} recent</span></div><div className="chat-list">{chat.length ? chat.slice(-8).map(m=><div className="chat-line" key={m.id}><span className="chat-avatar">{m.name?.[0]?.toUpperCase()}</span><div><b>{m.name}</b><p>{m.text}</p></div></div>) : <div className="empty-state">{loaded?'Be the first to cheer on the team.':'Loading recent chat…'}</div>}</div><form className="chat-form" onSubmit={sendChat}><input aria-label="Chat message" value={chatText} maxLength="300" onChange={e=>setChatText(e.target.value)} placeholder={token?'Send a message to the fans…':'Sign in to join the chat'} disabled={!token}/><button className="send-button" disabled={!token||!chatText.trim()}>Send ↗</button></form><small className="fine-print">Community guidelines apply · 5 messages per 10 seconds</small></section>
        <section data-mobile-tab="ask" data-active={activeTab==='ask'} className="panel ask-panel"><div className="panel-head"><div><span className="panel-kicker">ASK THE MATCH · AI</span><h2>Curious about the numbers?</h2></div><span className="ai-spark">✳</span></div><p className="muted-copy">Ask about match facts and stats. Answers are grounded in the live score data.</p><div className="suggestions"><button onClick={()=>setAskText('Who is the top scorer?')}>Top scorer?</button><button onClick={()=>setAskText('Who is the best bowler?')}>Best bowler?</button><button onClick={()=>setAskText('What is the current score?')}>Current score?</button><button onClick={()=>setAskText('What over is now?')}>Current over?</button><button onClick={()=>setAskText('Who is the current player?')}>Current players?</button><button onClick={()=>setAskText('How many runs in the current over?')}>Runs this over?</button><button onClick={()=>setAskText('How many wickets?')}>Wickets?</button><button onClick={()=>setAskText('How many sixes?')}>Sixes?</button><button onClick={()=>setAskText('How many extras?')}>Extras?</button><button onClick={()=>setAskText('Give the innings totals.')}>Innings totals?</button><button onClick={()=>setAskText('What happened on the last ball?')}>Last ball?</button></div><div className="ask-voice-tools">{voiceSupported&&<button type="button" className={`voice-button ${voiceListening?'listening':''}`} onClick={startVoiceAsk} aria-pressed={voiceListening}>{voiceListening?'Listening…':'🎙 Ask by voice'}</button>}<label className="read-aloud"><input type="checkbox" checked={voiceRead} onChange={e=>setVoiceRead(e.target.checked)}/> Read answer aloud</label></div><form className="ask-form" onSubmit={askMatch}><input aria-label="Ask the match question" value={askText} maxLength="300" onChange={e=>setAskText(e.target.value)} placeholder="Ask a match question…"/><button className="send-button" disabled={!askText.trim()}>Ask ↗</button></form>{askAnswer&&<div className="answer-box"><span>AI MATCH ANSWER</span><p>{askAnswer}</p></div>}<small className="fine-print">Only answers supported by recorded match facts are returned.</small></section>
      </div>
      <footer><span className="footer-brand">KRIKBUZZ LIVE</span><span>Built for the fans, one ball at a time.</span><span className="connection-foot">● {connection === 'live' ? 'Connected live' : 'Reconnecting'}</span></footer>
    </main>
  </div>;
}
