package com.krikbuzz.live.prediction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface PredictionRepository extends JpaRepository<Prediction,Long> {
    boolean existsByUserIdAndMatchIdAndCycleAndInningsAndOverNo(Long userId,String matchId,int cycle,int innings,int overNo);
    List<Prediction> findByMatchIdAndCycleAndInningsAndOverNoAndScoredFalse(String matchId,int cycle,int innings,int overNo);
    List<Prediction> findByMatchIdAndScoredTrueOrderByCreatedAtAsc(String matchId);
}
