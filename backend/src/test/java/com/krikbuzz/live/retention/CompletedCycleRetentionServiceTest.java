package com.krikbuzz.live.retention;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CompletedCycleRetentionServiceTest {
    @Test
    void prunesOnlyCyclesWithBothPersistedInningsSummaries() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq("demo"))).thenReturn(3);
        when(jdbc.queryForList(anyString(), eq(Integer.class), eq("demo"), eq(3))).thenReturn(List.of(1, 2));
        when(jdbc.update(anyString(), eq("demo"), eq(1))).thenReturn(100, 20, 2);
        when(jdbc.update(anyString(), eq("demo"), eq(2))).thenReturn(120, 25, 2);

        new CompletedCycleRetentionService(jdbc).pruneCompletedCycles();

        verify(jdbc).update("DELETE FROM predictions WHERE match_id = ? AND cycle = ?", "demo", 1);
        verify(jdbc).update("DELETE FROM balls WHERE match_id = ? AND cycle = ?", "demo", 1);
        verify(jdbc).update("DELETE FROM innings_summaries WHERE match_id = ? AND cycle = ?", "demo", 1);
        verify(jdbc).update("DELETE FROM predictions WHERE match_id = ? AND cycle = ?", "demo", 2);
        verify(jdbc).update("DELETE FROM balls WHERE match_id = ? AND cycle = ?", "demo", 2);
        verify(jdbc).update("DELETE FROM innings_summaries WHERE match_id = ? AND cycle = ?", "demo", 2);
    }

    @Test
    void keepsTheOnlyOrActiveCycle() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq("demo"))).thenReturn(1);

        new CompletedCycleRetentionService(jdbc).pruneCompletedCycles();

        verify(jdbc, never()).queryForList(anyString(), eq(Integer.class), eq("demo"), eq(1));
        verify(jdbc, never()).update(anyString(), eq("demo"), eq(1));
    }
}
