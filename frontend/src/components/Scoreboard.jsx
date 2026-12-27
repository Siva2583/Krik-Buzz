import { sumInningsScore } from '../lib/live-data.js';

const resultOf = ball => ball.isWicket ? 'W' : ball.extraType ? `${Number(ball.runsBat || 0) + Number(ball.extraRuns || 0)} ${ball.extraType === 'NO_BALL' ? 'NB' : ball.extraType === 'WIDE' ? 'WD' : 'EX'}` : String(ball.runsBat || 0);
const classOf = ball => ball.isWicket ? 'wicket' : !ball.extraType && ball.runsBat === 4 ? 'four' : !ball.extraType && ball.runsBat === 6 ? 'six' : '';

export default function Scoreboard({ score, balls, currentOver, loaded, connection, compact }) {
  const latestBall = balls[balls.length - 1];
  const inningsNo = latestBall?.innings || currentOver.innings || 1;
  const cycle = latestBall?.cycle || currentOver.cycle || 1;
  const currentInnings = (score.innings || []).find(item => item.innings === inningsNo);
  const inningsBalls = balls.filter(ball => ball.cycle === cycle && ball.innings === inningsNo);
  const liveFacts = inningsBalls.length ? inningsBalls.reduce((result, ball) => ({
    runs: result.runs + Number(ball.runsBat || 0) + Number(ball.extraRuns || 0),
    wickets: result.wickets + (ball.isWicket ? 1 : 0),
    legalBalls: result.legalBalls + (ball.isLegal ? 1 : 0)
  }), { runs: 0, wickets: 0, legalBalls: 0 }) : currentInnings;
  const total = liveFacts ? { runs: liveFacts.runs || 0, wickets: liveFacts.wickets || 0 } : sumInningsScore(score);
  const liveOver = latestBall
      ? { cycle: latestBall.cycle, innings: latestBall.innings, over: latestBall.overNo }
      : { cycle, innings: inningsNo, over: Math.max(0, currentOver.over - 1) };
  const overBalls = balls.filter(ball => ball.cycle === liveOver.cycle && ball.innings === liveOver.innings && ball.overNo === liveOver.over).slice(-6);
  const overs = liveFacts ? `${Math.floor(liveFacts.legalBalls / 6)}.${liveFacts.legalBalls % 6}` : score.overs || '0.0';
  const runRate = liveFacts?.legalBalls ? liveFacts.runs * 6 / liveFacts.legalBalls : Number(score.runRate || 0);
  const lastDelivery = overBalls.at(-1) || latestBall;

  return <>
    <section className="scoreboard" id="score" aria-label="Live match score">
      <div className="scoreboard-topline"><span className={`score-status ${connection}`}><i />{connection === 'live' ? 'Live' : connection === 'connecting' ? 'Connecting' : 'Reconnecting'}</span><span>India <b>v</b> Australia</span><span>Cycle {liveOver.cycle} · Innings {inningsNo}</span></div>
      <div className="scoreboard-main">
        <div className="score-primary"><div className="score-innings-label">India <span>· Batting</span></div><div className="score-total" aria-live="polite" aria-atomic="true">{total.runs}<span>/{total.wickets}</span></div><div className="score-details"><span>Overs <b>{overs}</b></span>{Number.isFinite(runRate) && <span>Run rate <b>{runRate.toFixed(2)}</b></span>}</div></div>
        <div className="score-context">
          <div className="score-player-strip">{lastDelivery?.batter && <div><small>At the crease</small><strong>{lastDelivery.batter}</strong></div>}{lastDelivery?.bowler && <div><small>Bowler</small><strong>{lastDelivery.bowler}</strong></div>}</div>
          <div className="current-over-heading"><span>This over</span>{overBalls.length > 0 && <strong>{overBalls.reduce((sum, ball) => sum + Number(ball.runsBat || 0) + Number(ball.extraRuns || 0), 0)} runs</strong>}</div>
          <div className="ball-chips" aria-label="Deliveries in current over">{overBalls.length ? overBalls.map(ball => <span key={ball.seq} className={`ball-chip ${classOf(ball)}`} title={ball.commentary || resultOf(ball)}>{resultOf(ball)}</span>) : <span className="over-empty">{loaded ? 'No deliveries this over' : 'Loading live score'}</span>}</div>
        </div>
      </div>
    </section>
    <div className={`scoreboard-compact ${compact ? 'visible' : ''}`} aria-hidden={!compact}>
      <span className={`score-status ${connection}`}><i />{connection === 'live' ? 'Live' : connection === 'connecting' ? 'Connecting' : 'Reconnecting'}</span>
      <strong className="compact-total">{total.runs}<span>/{total.wickets}</span></strong>
      <span className="compact-innings">INNINGS {inningsNo} · OVERS {overs}</span>
      <div className="ball-chips" aria-label="Latest deliveries">{overBalls.slice(-6).map(ball => <span key={ball.seq} className={`ball-chip ${classOf(ball)}`}>{resultOf(ball)}</span>)}</div>
    </div>
  </>;
}