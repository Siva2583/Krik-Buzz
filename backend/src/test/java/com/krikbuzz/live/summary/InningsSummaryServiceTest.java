package com.krikbuzz.live.summary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ai.GroqClient;
import com.krikbuzz.live.ball.Ball;
import com.krikbuzz.live.ball.BallRepository;
import com.krikbuzz.live.realtime.RealtimeFanout;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InningsSummaryServiceTest {
    @Test
    void fallbackUsesOnlyRecordedInningsFactsAndReturnsThreeHighlights() {
        BallRepository balls = mock(BallRepository.class);
        InningsSummaryRepository summaries = mock(InningsSummaryRepository.class);
        GroqClient groq = mock(GroqClient.class);
        when(groq.isConfigured()).thenReturn(false);
        when(summaries.existsByMatchIdAndCycleAndInnings("demo", 1, 1)).thenReturn(false);
        when(balls.findByMatchIdAndCycleAndInningsOrderBySeqAsc("demo", 1, 1)).thenReturn(List.of(
                new Ball("demo", 1, 1, 1, 0, 1, "Batter A", "Bowler A", 4, null, 0, true, false, null),
                new Ball("demo", 2, 1, 1, 0, 2, "Batter A", "Bowler A", 6, null, 0, true, false, null),
                new Ball("demo", 3, 1, 1, 0, 3, "Batter B", "Bowler A", 0, null, 0, true, true, "BOWLED")));
        when(summaries.saveAndFlush(any(InningsSummary.class))).thenAnswer(call -> call.getArgument(0));
        InningsSummaryService service = new InningsSummaryService(balls, summaries, groq, new ObjectMapper(), mock(RealtimeFanout.class), mock(PlatformTransactionManager.class));

        service.generateAndSave("demo", 1, 1);

        var saved = org.mockito.ArgumentCaptor.forClass(InningsSummary.class);
        org.mockito.Mockito.verify(summaries).saveAndFlush(saved.capture());
        assertEquals(10, saved.getValue().getRuns());
        assertEquals(1, saved.getValue().getWickets());
        assertEquals(3, saved.getValue().getHighlights().size());
        assertEquals("Batter A", saved.getValue().getHighlights().get(1).split(" top-scored")[0]);
    }
}
