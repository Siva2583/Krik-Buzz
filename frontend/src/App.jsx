import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { api, websocketUrl } from './api.js';
import Scoreboard from './components/Scoreboard.jsx';
import InningsSummary from './components/InningsSummary.jsx';
import { deliveryNotation, mergeOrderedBalls, upcomingPredictionOver } from './lib/live-data.js';

const MATCH = 'demo';
const tokenKey = 'krikbuzz.token';
const userKey = 'krikbuzz.user';
const safeJson = key => { try { return JSON.parse(sessionStorage.getItem(key) || 'null'); } catch { return null; } };
const readOfflineSnapshot = () => { try { return JSON.parse(localStorage.getItem('krikbuzz.offline.snapshot') || 'null'); } catch { return null; } };
const cacheBallFrame = ball => { try { const saved = readOfflineSnapshot() || {}; saved.balls = mergeOrderedBalls(saved.balls || [], [ball]).slice(-120); saved.savedAt = Date.now(); localStorage.setItem('krikbuzz.offline.snapshot', JSON.stringify(saved)); } catch { } };
const scoreValue = ball => Number(ball.runsBat || 0) + Number(ball.extraRuns || 0);
const extraLabel = value => value === 'NO_BALL' ? 'No ball' : value === 'WIDE' ? 'Wide' : value === 'BYE' ? 'Bye' : value ? value.replaceAll('_', ' ').toLowerCase() : '';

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
  const [askError, setAskError] = useState('');
  const [askBusy, setAskBusy] = useState(false);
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
  const [activeTab, setActiveTab] = useState('live');
  const [authMode, setAuthMode] = useState('login');
  const [authOpen, setAuthOpen] = useState(false);
  const [auth, setAuth] = useState({ name: '', email: '', password: '' });
  const [compactScore, setCompactScore] = useState(false);
  const lastSeqRef = useRef(Math.max(0, ...(initialSnapshot?.balls || []).map(ball => ball.seq || 0)));
  const initialFullSyncRef = useRef(true);
  const newestLiveSeqRef = useRef(0);
  const chatListRef = useRef(null);
  const chatPinnedRef = useRef(true);

  const refresh = useCallback(async () => {
    try {
      const cursor = lastSeqRef.current;
      const fullSync = initialFullSyncRef.current;
      initialFullSyncRef.current = false;
      const [m, b, l, c, s] = await Promise.all([
        api(`/api/matches/${MATCH}`),
        api(`/api/matches/${MATCH}/balls?since=${fullSync ? 0 : cursor}`),
        api(`/api/matches/${MATCH}/leaderboard`),
        api(`/api/matches/${MATCH}/chat`),
        api(`/api/matches/${MATCH}/summaries`)
      ]);
      let allBalls = b.balls || [];
      let replaceBallHistory = fullSync;
      if (!fullSync && cursor > 0 && allBalls.length === 0) {
        const replay = await api(`/api/matches/${MATCH}/balls?since=0`);
        const fullHistory = replay.balls || [];
        const serverMaxSeq = fullHistory.reduce((max, ball) => Math.max(max, ball.seq || 0), 0);
        if (serverMaxSeq < cursor) {
          allBalls = fullHistory;
          replaceBallHistory = true;
          lastSeqRef.current = Math.max(serverMaxSeq, newestLiveSeqRef.current);
        }
      }
      const allChat = c.messages || [];
      setMatch(m);
      setBalls(old => replaceBallHistory ? allBalls : mergeOrderedBalls(old, allBalls));
      if (replaceBallHistory) lastSeqRef.current = Math.max(newestLiveSeqRef.current, allBalls.reduce((max, ball) => Math.max(max, ball.seq || 0), 0));
      else lastSeqRef.current = Math.max(lastSeqRef.current, allBalls.reduce((max, ball) => Math.max(max, ball.seq || 0), 0));
      setLeaderboard(l.entries || []);
      setSummaries(s.summaries || []);
      setChat(old => {
        const merged = new Map(old.map(message => [message.id, message]));
        for (const message of allChat) merged.set(message.id, message);
        return [...merged.values()].sort((a, b) => new Date(a.createdAt) - new Date(b.createdAt)).slice(-50);
      });
      const previousSnapshot = readOfflineSnapshot() || initialSnapshot || {};
      const savedBalls = (replaceBallHistory ? allBalls : mergeOrderedBalls(previousSnapshot.balls || [], allBalls)).slice(-120);
      localStorage.setItem('krikbuzz.offline.snapshot', JSON.stringify({ match: m, balls: savedBalls, leaderboard: l.entries || [], chat: allChat.slice(-30), summaries: s.summaries || [], savedAt: Date.now() }));
      setOfflineSnapshot(false);
      setLoadError('');
      setLoaded(true);
    } catch (error) {
      initialFullSyncRef.current = true;
      try {
        const cached = JSON.parse(localStorage.getItem('krikbuzz.offline.snapshot') || 'null');
        if (cached) {
          setMatch(cached.match);
          setBalls(cached.balls || []);
          setLeaderboard(cached.leaderboard || []);
          setChat(cached.chat || []);
          setSummaries(cached.summaries || []);
          lastSeqRef.current = Math.max(0, ...(cached.balls || []).map(ball => ball.seq || 0));
          setOfflineSnapshot(true);
        }
      } catch {
        setLoadError(error.message);
      }
      setLoadError(error.message);
      setLoaded(true);
    }
  }, []);

  useEffect(() => {
    refresh();
    const id = setInterval(refresh, 5000);
    return () => clearInterval(id);
  }, [refresh]);

  useEffect(() => {
    const scoreboard = document.querySelector('.scoreboard');
    if (!scoreboard) return undefined;
    const compactAt = scoreboard.offsetTop + scoreboard.offsetHeight - 64;
    const onScroll = () => setCompactScore(window.scrollY >= compactAt);
    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, []);

  useEffect(() => {
    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    setVoiceSupported(Boolean(Recognition));
    const promptInstall = event => { event.preventDefault(); setInstallPrompt(event); };
    window.addEventListener('beforeinstallprompt', promptInstall);
    return () => window.removeEventListener('beforeinstallprompt', promptInstall);
  }, []);

  useEffect(() => {
    let disposed = false;
    let timer;
    let socket;
    let retryMs = 1000;
    let syncing = false;
    const pendingBalls = new Map();
    const mergeBallFrames = records => {
      setBalls(old => mergeOrderedBalls(old, records));
      newestLiveSeqRef.current = Math.max(newestLiveSeqRef.current, ...records.map(ball => ball.seq || 0));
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
      } catch {
        refresh();
      } finally {
        pendingBalls.clear();
        syncing = false;
      }
    };
    const connect = () => {
      if (disposed) return;
      setConnection('connecting');
      socket = new WebSocket(websocketUrl(MATCH, lastSeqRef.current));
      socket.onopen = () => {
        if (disposed) return;
        retryMs = 1000;
        setConnection('live');
        refresh();
      };
      socket.onmessage = event => {
        try {
          const message = JSON.parse(event.data);
          if (message.type === 'ball') {
            if (!Number.isInteger(message.seq) || message.seq <= lastSeqRef.current) return;
            if (syncing || message.seq > lastSeqRef.current + 1) {
              pendingBalls.set(message.seq, message.ball);
              if (!syncing) catchUp();
              return;
            }
            lastSeqRef.current = message.seq;
            mergeBallFrames([message.ball]);
          }
          if (message.type === 'commentary') setBalls(old => old.map(ball => ball.seq === message.seq ? { ...ball, commentary: message.commentary } : ball));
          if (message.type === 'leaderboard') setLeaderboard(message.entries || []);
          if (message.type === 'innings_summary') setSummaries(old => [message.summary, ...old.filter(summary => summary.id !== message.summary.id)].slice(0, 4));
          if (message.type === 'chat') setChat(old => [...old.filter(item => item.id !== message.message.id), message.message].slice(-50));
        } catch {
          refresh();
        }
      };
      socket.onclose = () => {
        if (disposed) return;
        setConnection('reconnecting');
        timer = setTimeout(connect, retryMs);
        retryMs = Math.min(retryMs * 2, 30000);
      };
      socket.onerror = () => socket.close();
    };
    connect();
    return () => {
      disposed = true;
      clearTimeout(timer);
      if (socket && socket.readyState < WebSocket.CLOSING) socket.close();
    };
  }, [refresh]);

  useLayoutEffect(() => {
    const list = chatListRef.current;
    if (list && chatPinnedRef.current) list.scrollTop = list.scrollHeight;
  }, [chat]);

  useEffect(() => {
    if (!authOpen) return undefined;
    const onKeyDown = event => { if (event.key === 'Escape') setAuthOpen(false); };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [authOpen]);

  const currentOver = useMemo(() => upcomingPredictionOver(balls), [balls]);
  const feedGroups = useMemo(() => {
    const grouped = new Map();
    for (const ball of balls.slice(-30)) {
      const key = `${ball.cycle}-${ball.innings}-${ball.overNo}`;
      if (!grouped.has(key)) grouped.set(key, { cycle: ball.cycle, innings: ball.innings, overNo: ball.overNo, balls: [], runs: 0 });
      const group = grouped.get(key);
      group.balls.push(ball);
      group.runs += scoreValue(ball);
    }
    return [...grouped.values()].reverse();
  }, [balls]);

  async function authenticate(event) {
    event.preventDefault();
    setBusy(true);
    setNotice('');
    try {
      const route = authMode === 'login' ? 'login' : 'signup';
      const body = authMode === 'login' ? { email: auth.email, password: auth.password } : auth;
      const result = await api(`/api/auth/${route}`, { method: 'POST', body: JSON.stringify(body) });
      sessionStorage.setItem(tokenKey, result.token);
      sessionStorage.setItem(userKey, JSON.stringify(result.user));
      setToken(result.token);
      setUser(result.user);
      setAuth({ name: '', email: '', password: '' });
      setAuthOpen(false);
      setNotice(`Welcome, ${result.user.name}.`);
    } catch (error) {
      setNotice(error.message);
    } finally {
      setBusy(false);
    }
  }

  function logout() {
    sessionStorage.removeItem(tokenKey);
    sessionStorage.removeItem(userKey);
    sessionStorage.removeItem('krikbuzz.prediction');
    setPredictedKey('');
    setToken('');
    setUser(null);
    setNotice('Signed out.');
  }

  async function sendChat(event) {
    event.preventDefault();
    if (!token) {
      setAuthOpen(true);
      return;
    }
    try {
      const sent = await api(`/api/matches/${MATCH}/chat`, { method: 'POST', token, body: JSON.stringify({ text: chatText }) });
      setChat(old => [...old.filter(message => message.id !== sent.id), sent].slice(-50));
      setChatText('');
      setNotice('Message sent.');
    } catch (error) {
      setNotice(error.message);
    }
  }

  async function submitPrediction(event) {
    event.preventDefault();
    if (!token) {
      setAuthOpen(true);
      return;
    }
    try {
      const prediction = await api(`/api/matches/${MATCH}/predictions`, { method: 'POST', token, body: JSON.stringify({ innings: currentOver.innings, over: currentOver.over, bucket }) });
      const lockKey = `${user.id}:${prediction.cycle}:${prediction.innings}:${prediction.over}`;
      setPredictedKey(lockKey);
      sessionStorage.setItem('krikbuzz.prediction', lockKey);
      setNotice(`Prediction locked for innings ${prediction.innings}, over ${prediction.over + 1}.`);
    } catch (error) {
      setNotice(error.message);
    }
  }

  function startVoiceAsk() {
    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!Recognition) {
      setAskError('Voice input is not supported in this browser.');
      return;
    }
    const recognition = new Recognition();
    recognition.lang = 'en-IN';
    recognition.interimResults = false;
    recognition.maxAlternatives = 1;
    recognition.onstart = () => setVoiceListening(true);
    recognition.onend = () => setVoiceListening(false);
    recognition.onerror = () => {
      setVoiceListening(false);
      setAskError('Voice input could not start. Check microphone permission and try again.');
    };
    recognition.onresult = event => setAskText(event.results[0][0].transcript.slice(0, 300));
    recognition.start();
  }

  async function togglePush() {
    if (!token) {
      setAuthOpen(true);
      return;
    }
    if (!('serviceWorker' in navigator) || !('PushManager' in window) || !('Notification' in window)) {
      setNotice('Push notifications are not supported in this browser.');
      return;
    }
    try {
      const registration = await navigator.serviceWorker.ready;
      const existing = await registration.pushManager.getSubscription();
      if (existing && pushEnabled) {
        await api('/api/push/subscriptions', { method: 'DELETE', token, body: JSON.stringify({ endpoint: existing.endpoint }) });
        await existing.unsubscribe();
        setPushEnabled(false);
        setNotice('Wicket alerts turned off.');
        return;
      }
      const permission = await Notification.requestPermission();
      if (permission !== 'granted') {
        setNotice('Notification permission was not granted.');
        return;
      }
      const { publicKey } = await api('/api/push/public-key');
      const normalizedKey = publicKey.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(publicKey.length / 4) * 4, '=');
      const applicationServerKey = Uint8Array.from(atob(normalizedKey), character => character.charCodeAt(0));
      const subscription = existing || await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey });
      const encode = value => btoa(String.fromCharCode(...new Uint8Array(value))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
      await api('/api/push/subscriptions', { method: 'POST', token, body: JSON.stringify({ endpoint: subscription.endpoint, p256dh: encode(subscription.getKey('p256dh')), auth: encode(subscription.getKey('auth')), matchId: MATCH }) });
      setPushEnabled(true);
      setNotice('Wicket alerts are on for this device.');
    } catch (error) {
      setNotice(error.message);
    }
  }

  async function installApp() {
    if (!installPrompt) return;
    await installPrompt.prompt();
    setInstallPrompt(null);
  }

  async function askMatch(event) {
    event?.preventDefault();
    if (!askText.trim() || askBusy) return;
    setAskBusy(true);
    setAskError('');
    setAskAnswer('');
    try {
      const result = await api(`/api/matches/${MATCH}/ask`, { method: 'POST', body: JSON.stringify({ question: askText }) });
      setAskAnswer(result.answer);
      if (voiceRead && 'speechSynthesis' in window) {
        window.speechSynthesis.cancel();
        window.speechSynthesis.speak(new SpeechSynthesisUtterance(result.answer));
      }
    } catch (error) {
      setAskError(error.message || 'The answer could not be loaded. Try again.');
    } finally {
      setAskBusy(false);
    }
  }

  async function simulate() {
    try {
      await api(`/api/matches/${MATCH}/simulate`, { method: 'POST', token, body: JSON.stringify({ count: 1 }) });
      setNotice('Delivery simulated.');
    } catch (error) {
      setNotice(error.message);
    }
  }

  const score = match?.score || { runs: 0, wickets: 0, overs: '0.0', runRate: 0, innings: [] };
  const activePredictionKey = `${user?.id || 'guest'}:${currentOver.cycle}:${currentOver.innings}:${currentOver.over}`;
  const predictionLocked = predictedKey === activePredictionKey;

  function rememberChatPosition(event) {
    const list = event.currentTarget;
    chatPinnedRef.current = list.scrollHeight - list.scrollTop - list.clientHeight < 48;
  }

  return <div className="app-shell">
    <header className="topbar">
      <a className="brand" href="#top" aria-label="Krikbuzz home"><span className="brand-mark">K</span><span className="brand-name">Krikbuzz</span></a>
      <nav className="primary-nav" aria-label="Match sections"><a href="#score">Match</a><a href="#feed">Commentary</a><a href="#fan-chat">Fan chat</a></nav>
      <div className="top-actions">
        {installPrompt && <button className="button button-secondary install-button" onClick={installApp}>Install app</button>}
        {user?.role === 'ADMIN' && <button className="button button-secondary" onClick={simulate}>Simulate ball</button>}
        <span className={`live-indicator ${connection}`}><span />{connection === 'live' ? 'Live' : connection === 'connecting' ? 'Connecting' : 'Reconnecting'}</span>
        {user ? <div className="user-actions"><span className="user-name">{user.name}</span><button className="button button-quiet" onClick={logout}>Sign out</button></div> : <button className="button button-primary" onClick={() => setAuthOpen(true)}>Sign in</button>}
      </div>
    </header>

    <main id="top" className="page">
      <Scoreboard score={score} balls={balls} currentOver={currentOver} loaded={loaded} connection={connection} compact={compactScore} />
      <nav className="mobile-tabs" aria-label="Match centre sections">
        {[["live", "Live"], ["predict", "Predict"], ["chat", "Chat"], ["ask", "Ask"]].map(([id, label]) => <button key={id} type="button" aria-pressed={activeTab === id} className={activeTab === id ? 'active' : ''} onClick={() => setActiveTab(id)}>{label}</button>)}
      </nav>
      {notice && <div className="notice" role="status"><span>{notice}</span><button aria-label="Dismiss notice" onClick={() => setNotice('')}>×</button></div>}
      {connection !== 'live' && <div className="status-banner" role="status">{connection === 'connecting' ? 'Connecting to live match…' : 'Connection interrupted. Reconnecting and replaying missed deliveries…'}</div>}
      {offlineSnapshot && <div className="status-banner offline" role="status">Offline scorecard · showing saved match data from {new Date(JSON.parse(localStorage.getItem('krikbuzz.offline.snapshot') || '{"savedAt":0}').savedAt || 0).toLocaleTimeString()}</div>}
      {loadError && !offlineSnapshot && <div className="status-banner error" role="alert"><span>Live data is unavailable: {loadError}</span><button className="button button-secondary" onClick={refresh}>Retry</button></div>}

      <div className="match-layout">
        <section data-mobile-tab="live" data-active={activeTab === 'live'} className="panel commentary-panel" id="feed" aria-labelledby="commentary-title">
          <div className="section-heading"><h1 id="commentary-title">Ball by ball</h1><span className="section-meta">{balls.length} recorded deliveries</span></div>
          <InningsSummary summary={summaries[0]} />
          {!loaded ? <div className="empty-state">Loading commentary…</div> : feedGroups.length ? <div className="commentary-groups">
            {feedGroups.map(group => <section className="over-group" key={`${group.cycle}-${group.innings}-${group.overNo}`}>
              <div className="over-heading"><span>Over {group.overNo + 1}</span><span>{group.runs} runs</span></div>
              {group.balls.map(ball => <article className={`delivery-row ${ball.isWicket ? 'is-wicket' : ball.runsBat === 4 ? 'is-four' : ball.runsBat === 6 ? 'is-six' : 'is-dot'}`} key={ball.seq}>
                <span className="delivery-number">{deliveryNotation(ball)}</span>
                <div className="delivery-copy">
                  <div className="delivery-title"><strong>{ball.bowler}</strong><span>to</span><strong>{ball.batter}</strong>{ball.isWicket && <span className="delivery-tag wicket">Wicket</span>}{ball.extraType && <span className="delivery-tag extra">{extraLabel(ball.extraType)}</span>}</div>
                  <p>{ball.commentary || (ball.isWicket ? `${ball.batter} is out.` : ball.runsBat === 4 ? 'Four.' : ball.runsBat === 6 ? 'Six.' : `${scoreValue(ball)} ${scoreValue(ball) === 1 ? 'run' : 'runs'} from the delivery.`)}</p>
                </div>
                <span className={`delivery-runs ${ball.isWicket ? 'wicket' : ball.runsBat === 4 ? 'four' : ball.runsBat === 6 ? 'six' : ''}`}>{ball.isWicket ? 'W' : scoreValue(ball)}</span>
              </article>)}
            </section>)}
          </div> : <div className="empty-state">{loadError ? 'Live commentary is unavailable.' : 'Waiting for the first delivery.'}</div>}
        </section>

        <aside className="right-rail">
          <section data-mobile-tab="predict" data-active={activeTab === 'predict'} className="panel prediction-panel" aria-labelledby="prediction-title">
            <div className="section-heading"><h2 id="prediction-title">Predict the over</h2><span className="section-meta">{currentOver.unavailable ? 'No next over' : `Innings ${currentOver.innings} · Over ${currentOver.over + 1}`}</span></div>
            <p className="section-copy">Choose the total runs before the over begins.</p>
            <form onSubmit={submitPrediction}>
              <div className="bucket-row">{['0-5', '6-10', '11+'].map(value => <button type="button" key={value} className={`bucket ${bucket === value ? 'active' : ''}`} aria-pressed={bucket === value} onClick={() => setBucket(value)}>{value}</button>)}</div>
              <button className="button button-primary full" disabled={predictionLocked || currentOver.unavailable}>{predictionLocked ? 'Prediction locked' : currentOver.unavailable ? 'Innings in progress' : token ? 'Lock prediction' : 'Sign in to predict'}</button>
              {predictionLocked && <p className="inline-note" role="status">Your pick is locked. Points appear after the over completes.</p>}
            </form>
            <button className="button button-secondary full push-toggle" onClick={togglePush}>{pushEnabled ? 'Turn off wicket alerts' : token ? 'Enable wicket alerts' : 'Sign in for wicket alerts'}</button>
          </section>

          <section data-mobile-tab="predict" data-active={activeTab === 'predict'} className="panel leaderboard-panel" aria-labelledby="leaderboard-title">
            <div className="section-heading"><h2 id="leaderboard-title">Leaderboard</h2><span className="section-meta">Top fans</span></div>
            {leaderboard.length ? <ol className="leaderboard-list">{leaderboard.slice(0, 5).map((entry, index) => <li className={`leader-row ${index === 0 ? 'leader-top' : ''}`} key={entry.userId}><span className="leader-rank">{String(index + 1).padStart(2, '0')}</span><span className="leader-name">{entry.name}</span><strong>{entry.points}<small> pts</small></strong></li>)}</ol> : <div className="empty-state compact-empty">{loaded ? 'Points appear after an over is scored.' : 'Loading leaderboard…'}</div>}
          </section>

          <section data-mobile-tab="ask" data-active={activeTab === 'ask'} className="panel ask-panel" aria-labelledby="ask-title">
            <div className="section-heading"><h2 id="ask-title">Ask the match</h2></div>
            <p className="section-copy">Answers use recorded match facts.</p>
            <div className="suggestions" aria-label="Suggested questions">
              {[["Top scorer", "Who is the top scorer?"], ["Current score", "What is the current score?"], ["Current over", "What over is now?"], ["Last ball", "What happened on the last ball?"]].map(([label, question]) => <button type="button" key={label} className="suggestion" onClick={() => setAskText(question)}>{label}</button>)}
            </div>
            <form className="ask-form" onSubmit={askMatch}>
              <div className="ask-input-wrap"><input aria-label="Ask a match question" value={askText} maxLength="300" onChange={event => setAskText(event.target.value)} placeholder="Ask about the match"/><button type="button" className={`mic-button ${voiceListening ? 'listening' : ''}`} onClick={startVoiceAsk} aria-label={voiceSupported ? voiceListening ? 'Stop voice input' : 'Ask by voice' : 'Voice input unavailable'} disabled={!voiceSupported || voiceListening}><svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true"><path d="M12 14a3 3 0 0 0 3-3V6a3 3 0 0 0-6 0v5a3 3 0 0 0 3 3Zm5-3a5 5 0 0 1-10 0H5a7 7 0 0 0 6 6.93V21h2v-3.07A7 7 0 0 0 19 11h-2Z" fill="currentColor"/></svg></button></div>
              <button className="button button-primary" disabled={!askText.trim() || askBusy}>{askBusy ? 'Asking…' : 'Ask'}</button>
            </form>
            <div className="ask-tools"><label><input type="checkbox" checked={voiceRead} onChange={event => setVoiceRead(event.target.checked)}/> Read answer aloud</label></div>
            {askBusy && <div className="ask-result" role="status">Checking the scorecard…</div>}
            {askError && <div className="ask-result error" role="alert"><span>{askError}</span><button className="button button-secondary" onClick={() => askMatch()}>Retry</button></div>}
            {askAnswer && <div className="ask-result" aria-live="polite"><strong>Answer</strong><p>{askAnswer}</p></div>}
          </section>

          <section data-mobile-tab="chat" data-active={activeTab === 'chat'} className="panel chat-panel" id="fan-chat" aria-labelledby="chat-title">
            <div className="section-heading"><h2 id="chat-title">Fan chat</h2><span className="section-meta">{chat.length} recent</span></div>
            <div className="chat-list" ref={chatListRef} onScroll={rememberChatPosition} aria-live="polite">
              {chat.length ? chat.slice(-50).map(message => <article className="chat-message" key={message.id}><strong>{message.name}</strong><p>{message.text}</p></article>) : <div className="empty-state compact-empty">{loaded ? 'Be the first to cheer on the team.' : 'Loading chat…'}</div>}
            </div>
            <form className="chat-form" onSubmit={sendChat}><input aria-label="Chat message" value={chatText} maxLength="300" onChange={event => setChatText(event.target.value)} placeholder={token ? 'Write a message' : 'Sign in to join the chat'} /><button className="button button-primary" disabled={!chatText.trim()}>Send</button></form>
            <p className="inline-note">Community guidelines apply · 5 messages per 10 seconds</p>
          </section>
        </aside>
      </div>

      <footer className="page-footer"><span>Krikbuzz Live</span><span className={`footer-status ${connection}`}>{connection === 'live' ? 'Live connection' : connection === 'connecting' ? 'Connecting' : 'Reconnecting'}</span></footer>
    </main>

    {authOpen && <div className="modal-backdrop" onMouseDown={event => { if (event.target === event.currentTarget) setAuthOpen(false); }}>
      <section className="auth-modal" role="dialog" aria-modal="true" aria-labelledby="auth-title">
        <div className="section-heading"><h2 id="auth-title">{authMode === 'login' ? 'Sign in' : 'Create an account'}</h2><button className="button button-quiet close-modal" onClick={() => setAuthOpen(false)} aria-label="Close sign-in dialog">Close</button></div>
        <div className="auth-tabs"><button className={authMode === 'login' ? 'selected' : ''} onClick={() => setAuthMode('login')}>Sign in</button><button className={authMode === 'signup' ? 'selected' : ''} onClick={() => setAuthMode('signup')}>Create account</button></div>
        <form className="auth-form" onSubmit={authenticate}>{authMode === 'signup' && <input aria-label="Your name" placeholder="Your name" required maxLength="100" value={auth.name} onChange={event => setAuth({ ...auth, name: event.target.value })}/>}<input aria-label="Email address" type="email" placeholder="Email address" required value={auth.email} onChange={event => setAuth({ ...auth, email: event.target.value })}/><input aria-label="Password" type="password" placeholder="Password" required minLength="8" value={auth.password} onChange={event => setAuth({ ...auth, password: event.target.value })}/><button className="button button-primary full" disabled={busy}>{busy ? 'Please wait…' : authMode === 'login' ? 'Sign in' : 'Create account'}</button></form>
      </section>
    </div>}
  </div>;
}
