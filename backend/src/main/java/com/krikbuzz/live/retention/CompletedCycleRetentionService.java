package com.krikbuzz.live.retention;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CompletedCycleRetentionService {
    private static final Logger log = LoggerFactory.getLogger(CompletedCycleRetentionService.class);
    private static final String MATCH_ID = "demo";

    private final JdbcTemplate jdbc;

    public CompletedCycleRetentionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    @Transactional
    public void pruneCompletedCycles() {
        Integer activeCycle = jdbc.queryForObject(
                "SELECT COALESCE(MAX(cycle), 1) FROM balls WHERE match_id = ?",
                Integer.class,
                MATCH_ID
        );
        if (activeCycle == null || activeCycle <= 1) return;

        List<Integer> completedCycles = jdbc.queryForList(
                "SELECT cycle FROM innings_summaries WHERE match_id = ? AND cycle < ? "
                        + "GROUP BY cycle HAVING COUNT(DISTINCT innings) = 2 ORDER BY cycle",
                Integer.class,
                MATCH_ID,
                activeCycle
        );

        for (Integer cycle : completedCycles) {
            int predictions = jdbc.update(
                    "DELETE FROM predictions WHERE match_id = ? AND cycle = ?",
                    MATCH_ID,
                    cycle
            );
            int balls = jdbc.update(
                    "DELETE FROM balls WHERE match_id = ? AND cycle = ?",
                    MATCH_ID,
                    cycle
            );
            int summaries = jdbc.update(
                    "DELETE FROM innings_summaries WHERE match_id = ? AND cycle = ?",
                    MATCH_ID,
                    cycle
            );
            log.info("Pruned completed match cycle {}: {} balls, {} predictions, {} summaries", cycle, balls, predictions, summaries);
        }
    }
}
