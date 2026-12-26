package com.krikbuzz.live.summary;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface InningsSummaryRepository extends JpaRepository<InningsSummary, Long> {
    boolean existsByMatchIdAndCycleAndInnings(String matchId, int cycle, int innings);
    List<InningsSummary> findTop4ByMatchIdOrderByCycleDescInningsDesc(String matchId);
}
