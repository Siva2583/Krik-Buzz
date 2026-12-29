package com.krikbuzz.live.retention;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class CompletedCycleRetentionService {
    private static final Logger log =
            LoggerFactory.getLogger(CompletedCycleRetentionService.class);

    private static final String MATCH_ID = "demo";
    private static final int CHAT_DELETE_BATCH_SIZE = 500;

    private final JdbcTemplate jdbc;
    private final int retentionHours;

    public CompletedCycleRetentionService(
            JdbcTemplate jdbc,
            @Value("${app.retention.hours:8}") int retentionHours) {
        if (retentionHours < 1) {
            throw new IllegalArgumentException("app.retention.hours must be at least 1");
        }
        this.jdbc = jdbc;
        this.retentionHours = retentionHours;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    @Transactional
    public void pruneExpiredMatchData() {
        Instant cutoff = Instant.now().minus(retentionHours, ChronoUnit.HOURS);

        int deletedChat = deleteOldChatBatch(cutoff);
        if (deletedChat > 0) {
            log.info("Deleted {} chat messages older than {} hours",
                    deletedChat, retentionHours);
        }

        Integer activeCycle = jdbc.queryForObject(
                "SELECT COALESCE(MAX(cycle), 1) FROM balls WHERE match_id = ?",
                Integer.class,
                MATCH_ID
        );

        if (activeCycle == null || activeCycle <= 1) {
            return;
        }

        List<Integer> eligibleCycles = jdbc.queryForList(
                """
                SELECT s.cycle
                FROM innings_summaries s
                WHERE s.match_id = ?
                  AND s.cycle < ?
                GROUP BY s.cycle
                HAVING COUNT(DISTINCT s.innings) = 2
                   AND (
                       SELECT MAX(b.created_at)
                       FROM balls b
                       WHERE b.match_id = ?
                         AND b.cycle = s.cycle
                   ) < ?
                ORDER BY s.cycle
                LIMIT 1
                """,
                Integer.class,
                MATCH_ID,
                activeCycle,
                MATCH_ID,
                cutoff
        );

        for (Integer cycle : eligibleCycles) {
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

            log.info(
                    "Pruned completed cycle {}: {} balls, {} predictions, {} summaries",
                    cycle, balls, predictions, summaries
            );
        }
    }

    private int deleteOldChatBatch(Instant cutoff) {
        return jdbc.update(
                """
                DELETE FROM chat_messages
                WHERE id IN (
                    SELECT id
                    FROM chat_messages
                    WHERE created_at < ?
                    ORDER BY created_at
                    LIMIT ?
                )
                """,
                cutoff,
                CHAT_DELETE_BATCH_SIZE
        );
    }
}
