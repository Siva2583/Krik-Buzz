package com.krikbuzz.live.prediction;

import com.krikbuzz.live.ball.Ball;
import com.krikbuzz.live.ball.BallRepository;
import com.krikbuzz.live.realtime.RealtimeFanout;
import com.krikbuzz.live.sim.MatchLockRegistry;
import com.krikbuzz.live.user.UserRepository;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PredictionServiceTest {
    @Test
    void scoresTheFinalPartialOverWhenTheInningsEndsOnTenWickets() {
        PredictionRepository predictions = mock(PredictionRepository.class);
        BallRepository balls = mock(BallRepository.class);
        when(balls.countByMatchIdAndCycleAndInningsAndLegalTrue("demo", 1, 1)).thenReturn(5L);
        when(balls.countByMatchIdAndCycleAndInningsAndWicketTrue("demo", 1, 1)).thenReturn(10L);
        when(balls.findByMatchIdAndCycleAndInningsAndOverNoOrderBySeqAsc("demo", 1, 1, 4)).thenReturn(List.of(
                new Ball("demo", 18, 1, 1, 4, 4, "Batter", "Bowler", 4, null, 0, true, false, null),
                new Ball("demo", 19, 1, 1, 4, 5, "Batter", "Bowler", 4, null, 0, true, true, "BOWLED")));
        Prediction prediction = new Prediction(9L, "demo", 1, 1, 4, PredictionBucket.SIX_TO_TEN);
        when(predictions.findByMatchIdAndCycleAndInningsAndOverNoAndScoredFalse("demo", 1, 1, 4)).thenReturn(List.of(prediction));
        when(predictions.findByMatchIdAndScoredTrueOrderByCreatedAtAsc("demo")).thenReturn(List.of(prediction));
        PredictionService service = new PredictionService(predictions, balls, mock(UserRepository.class), mock(MatchLockRegistry.class), mock(RealtimeFanout.class));

        service.scoreCompletedOver(new Ball("demo", 19, 1, 1, 4, 5, "Batter", "Bowler", 4, null, 0, true, true, "BOWLED"));

        assertEquals(10, prediction.getPoints());
        verify(predictions).saveAll(List.of(prediction));
    }
}
