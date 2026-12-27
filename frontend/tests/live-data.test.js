import test from 'node:test';
import assert from 'node:assert/strict';
import { upcomingPredictionOver, mergeOrderedBalls, sumInningsScore, deliveryNotation } from '../src/lib/live-data.js';

test('empty feed points to the first over', () => {
  assert.deepEqual(upcomingPredictionOver([]), { cycle: 1, innings: 1, over: 0, unavailable: false });
});

test('an active over targets the following unstarted over', () => {
  const balls = [
    { seq: 1, cycle: 1, innings: 1, overNo: 0, legalBallNo: 1, isLegal: true },
    { seq: 2, cycle: 1, innings: 1, overNo: 0, legalBallNo: 1, isLegal: false }
  ];
  assert.equal(upcomingPredictionOver(balls).over, 1);
});

test('an ended first innings advances to innings two', () => {
  const balls = Array.from({ length: 120 }, (_, index) => ({ seq: index + 1, cycle: 2, innings: 1, overNo: Math.floor(index / 6), legalBallNo: index % 6 + 1, isLegal: true }));
  assert.deepEqual(upcomingPredictionOver(balls), { cycle: 2, innings: 2, over: 0, unavailable: false });
});

test('a started final over has no prediction target after it', () => {
  const balls = [{ seq: 1, cycle: 1, innings: 1, overNo: 19, legalBallNo: 2, isLegal: true }];
  assert.equal(upcomingPredictionOver(balls).unavailable, true);
});

test('headline total sums runs and wickets from the active cycle innings', () => {
  assert.deepEqual(sumInningsScore({
    runs: 40,
    wickets: 2,
    innings: [
      { innings: 1, runs: 145, wickets: 5 },
      { innings: 2, runs: 40, wickets: 2 }
    ]
  }), { runs: 185, wickets: 7 });
});

test('headline total falls back when per-innings facts are unavailable', () => {
  assert.deepEqual(sumInningsScore({ runs: 12, wickets: 1 }), { runs: 12, wickets: 1 });
});

test('delivery notation uses one-based over and legal-ball position', () => {
  assert.equal(deliveryNotation({ overNo: 16, legalBallNo: 2 }), '17.2');
  assert.equal(deliveryNotation({ overNo: 16, legalBallNo: 0, extraType: 'WIDE' }), '17.0');
});

test('ball replay sorts and merges commentary without duplicates', () => {
  const current = [{ seq: 2, commentary: 'AI line' }];
  const incoming = [{ seq: 3, commentary: null }, { seq: 2, commentary: null }, { seq: 1, commentary: 'first' }];
  assert.deepEqual(mergeOrderedBalls(current, incoming), [
    { seq: 1, commentary: 'first' },
    { seq: 2, commentary: 'AI line' },
    { seq: 3, commentary: undefined }
  ]);
});
