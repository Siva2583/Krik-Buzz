package com.krikbuzz.live.score;
import com.krikbuzz.live.ball.*;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class ScoreboardService {
    private final BallRepository repository;
    public ScoreboardService(BallRepository repository){this.repository=repository;}
    public MatchScore score(String matchId){return calculate(matchId,repository.findByMatchIdOrderBySeqAsc(matchId));}
    public static MatchScore calculate(String matchId,List<Ball> balls){
        int activeCycle=balls.stream().mapToInt(Ball::getCycle).max().orElse(1);
        Map<Integer,InningsScore> totals=new TreeMap<>();long allRuns=0,allLegal=0;int allWickets=0;
        for(Ball b:balls){if(b.getCycle()!=activeCycle)continue;int runs=b.getRunsBat()+b.getExtraRuns();allRuns+=runs;if(b.isLegal())allLegal++;if(b.isWicket())allWickets++;
            InningsScore old=totals.getOrDefault(b.getInnings(),new InningsScore(b.getInnings(),0,0,0,0,0));
            totals.put(b.getInnings(),new InningsScore(b.getInnings(),old.runs()+runs,old.wickets()+(b.isWicket()?1:0),old.legalBalls()+(b.isLegal()?1:0),old.fours()+(b.getRunsBat()==4?1:0),old.sixes()+(b.getRunsBat()==6?1:0)));
        }
        double rr=allLegal==0?0.0:(double)allRuns*6.0/allLegal;
        return new MatchScore(matchId,allRuns,allWickets,allLegal/6+"."+allLegal%6,rr,List.copyOf(totals.values()));
    }
    public record MatchScore(String matchId,long runs,int wickets,String overs,double runRate,List<InningsScore> innings){}
    public record InningsScore(int innings,long runs,int wickets,long legalBalls,long fours,long sixes){}
}
