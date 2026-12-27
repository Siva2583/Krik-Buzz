export function upcomingPredictionOver(balls) {
  const last = balls[balls.length - 1];
  if (!last) return { cycle: 1, innings: 1, over: 0, unavailable: false };
  const currentInnings = balls.filter(ball => ball.cycle === last.cycle && ball.innings === last.innings);
  const ended = currentInnings.filter(ball => ball.isLegal).length >= 120 || currentInnings.filter(ball => ball.isWicket).length >= 10;
  if (ended) return last.innings === 1 ? { cycle: last.cycle, innings: 2, over: 0, unavailable: false } : { cycle: last.cycle + 1, innings: 1, over: 0, unavailable: false };
  if (last.overNo >= 19 && last.legalBallNo < 6) return { cycle: last.cycle, innings: last.innings, over: 19, unavailable: true };
  const over = last.overNo + 1;
  return { cycle: last.cycle, innings: last.innings, over, unavailable: over >= 20 };
}

export function sumInningsScore(score) {
  const innings = Array.isArray(score?.innings) ? score.innings : [];
  if (!innings.length) {
    return {
      runs: Number(score?.runs) || 0,
      wickets: Number(score?.wickets) || 0
    };
  }
  return innings.reduce((total, item) => ({
    runs: total.runs + (Number(item.runs) || 0),
    wickets: total.wickets + (Number(item.wickets) || 0)
  }), { runs: 0, wickets: 0 });
}

export function deliveryNotation(ball) {
  const over = Number.isInteger(ball?.overNo) ? ball.overNo + 1 : 1;
  const ballInOver = Number.isInteger(ball?.legalBallNo) ? ball.legalBallNo : 0;
  return `${over}.${ballInOver}`;
}

export function mergeOrderedBalls(current, incoming) {
  const merged = new Map(current.map(ball => [ball.seq, ball]));
  for (const ball of incoming) {
    const previous = merged.get(ball.seq);
    merged.set(ball.seq, { ...previous, ...ball, commentary: ball.commentary ?? previous?.commentary });
  }
  return [...merged.values()].sort((a, b) => a.seq - b.seq);
}
