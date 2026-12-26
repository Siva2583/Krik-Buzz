package com.krikbuzz.live.ball;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface BallRepository extends JpaRepository<Ball, Long> {
    Optional<Ball> findTopByMatchIdOrderBySeqDesc(String matchId);
    List<Ball> findByMatchIdAndSeqGreaterThanOrderBySeqAsc(String matchId, long since);
    List<Ball> findByMatchIdOrderBySeqAsc(String matchId);
    long countByMatchIdAndCycleAndInningsAndLegalTrue(String matchId, int cycle, int innings);
    long countByMatchIdAndCycleAndInningsAndWicketTrue(String matchId, int cycle, int innings);
    long countByMatchIdAndCycleAndInningsAndLegalTrueAndOverNo(String matchId, int cycle, int innings, int overNo);
    List<Ball> findByMatchIdAndCycleAndInningsAndOverNoOrderBySeqAsc(String matchId,int cycle,int innings,int overNo);
    List<Ball> findByMatchIdAndCycleAndInningsOrderBySeqAsc(String matchId, int cycle, int innings);
}
