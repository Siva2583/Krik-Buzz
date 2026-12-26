export default function Scoreboard({ score, balls, currentOver, loaded, connection }) {
  const latestBall = balls[balls.length - 1];
  const liveOver = latestBall ? { cycle: latestBall.cycle, innings: latestBall.innings, over: latestBall.overNo } : currentOver;
  const overBalls = balls.filter(ball => ball.cycle === liveOver.cycle && ball.innings === liveOver.innings && ball.overNo === liveOver.over);
  const lastNine = overBalls.slice(-6);
  const resultLabel = ball => ball.isWicket ? 'W' : ball.extraType ? `${ball.runsBat + ball.extraRuns} ${ball.extraType.replace('_', '')}` : String(ball.runsBat);
  const resultClass = ball => ball.isWicket ? 'wicket' : ball.runsBat === 6 && !ball.extraType ? 'six' : ball.runsBat === 4 && !ball.extraType ? 'four' : '';

  return <section className="scoreboard" id="score" aria-label="Live match score">
    <div className="scoreboard-topline"><span className={`score-status ${connection === 'live' ? 'is-live' : ''}`}><i />{connection === 'live' ? 'LIVE' : connection.toUpperCase()}</span><span>DEMO MATCH · INNINGS {liveOver.innings}</span></div>
    <div className="scoreboard-main">
      <div className="score-team"><span className="team-label">INDIA <span className="batting">BATTING</span></span><div className="score-total" aria-live="polite" aria-atomic="true">{score.runs}<span>/{score.wickets}</span></div><div className="score-details"><span>OVERS <b>{score.overs}</b></span><span>RUN RATE <b>{Number(score.runRate).toFixed(2)}</b></span></div></div>
      <div className="scoreboard-side"><div className="current-over-heading"><span>CURRENT OVER</span><b>{liveOver.over + 1}</b></div><div className="ball-chips" aria-label="Deliveries in current over">{lastNine.length ? lastNine.map(ball => <span key={ball.seq} className={`ball-chip ${resultClass(ball)}`} title={ball.commentary || resultLabel(ball)}>{resultLabel(ball)}</span>) : <span className="over-empty">{loaded ? 'Over yet to begin' : 'Loading over…'}</span>}</div><div className="innings-grid">{(score.innings || []).slice(0, 2).map(innings => <div className="innings-box" key={innings.innings}><span>INNINGS {innings.innings}</span><b>{innings.runs}/{innings.wickets}</b><small>{Math.floor(innings.legalBalls / 6)}.{innings.legalBalls % 6} overs</small></div>)}</div></div>
    </div>
  </section>;
}
