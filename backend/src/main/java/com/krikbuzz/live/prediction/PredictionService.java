package com.krikbuzz.live.prediction;
import com.krikbuzz.live.ball.*;
import com.krikbuzz.live.realtime.RealtimeFanout;
import com.krikbuzz.live.sim.MatchLockRegistry;
import com.krikbuzz.live.user.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import java.util.concurrent.locks.Lock;

@Service
public class PredictionService {
    private final PredictionRepository predictions;private final BallRepository balls;private final UserRepository users;
    private final MatchLockRegistry locks;private final RealtimeFanout socket;
    public PredictionService(PredictionRepository p,BallRepository b,UserRepository u,MatchLockRegistry l,RealtimeFanout s){predictions=p;balls=b;users=u;locks=l;socket=s;}
    @Transactional
    public PredictionView submit(String email,String matchId,int innings,int over,String rawBucket){
        AppUser user=users.findByEmailIgnoreCase(email).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Unknown user"));
        final PredictionBucket bucket;
        try{bucket=PredictionBucket.parse(rawBucket);}catch(IllegalArgumentException e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,e.getMessage());}
        if(innings<1||innings>2||over<0||over>19)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"innings must be 1-2 and over must be 0-19");
        Lock lock=locks.lockFor(matchId);lock.lock();
        try{
            Ball last=balls.findTopByMatchIdOrderBySeqDesc(matchId).orElse(null);
            int cycle=last==null?1:last.getCycle();
            int currentInnings=last==null?1:last.getInnings();
            if(last!=null && (balls.countByMatchIdAndCycleAndInningsAndLegalTrue(matchId,cycle,currentInnings)>=120
                    || balls.countByMatchIdAndCycleAndInningsAndWicketTrue(matchId,cycle,currentInnings)>=10)){
                if(currentInnings==1)currentInnings=2;else{cycle++;currentInnings=1;}
            }
            if(innings!=currentInnings)throw new ResponseStatusException(HttpStatus.CONFLICT,"Predictions are only accepted for the current innings");
            if(!balls.findByMatchIdAndCycleAndInningsAndOverNoOrderBySeqAsc(matchId,cycle,innings,over).isEmpty())
                throw new ResponseStatusException(HttpStatus.CONFLICT,"That over has already started");
            if(predictions.existsByUserIdAndMatchIdAndCycleAndInningsAndOverNo(user.getId(),matchId,cycle,innings,over))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"You already predicted this over");
            try{
                Prediction saved=predictions.saveAndFlush(new Prediction(user.getId(),matchId,cycle,innings,over,bucket));
                return view(saved);
            }catch(DataIntegrityViolationException e){throw new ResponseStatusException(HttpStatus.CONFLICT,"You already predicted this over");}
        }finally{locks.releaseAfterTransaction(lock);}
    }
    @Transactional
    public void scoreCompletedOver(Ball completedBall){
        boolean overComplete=completedBall.isLegal()&&completedBall.getLegalBallNo()==6;
        boolean inningsComplete=balls.countByMatchIdAndCycleAndInningsAndLegalTrue(completedBall.getMatchId(),completedBall.getCycle(),completedBall.getInnings())>=120
                ||balls.countByMatchIdAndCycleAndInningsAndWicketTrue(completedBall.getMatchId(),completedBall.getCycle(),completedBall.getInnings())>=10;
        if(!overComplete&&!inningsComplete)return;
        List<Ball> overBalls=balls.findByMatchIdAndCycleAndInningsAndOverNoOrderBySeqAsc(completedBall.getMatchId(),completedBall.getCycle(),completedBall.getInnings(),completedBall.getOverNo());
        int runs=overBalls.stream().mapToInt(b->b.getRunsBat()+b.getExtraRuns()).sum();
        List<Prediction> pending=predictions.findByMatchIdAndCycleAndInningsAndOverNoAndScoredFalse(completedBall.getMatchId(),completedBall.getCycle(),completedBall.getInnings(),completedBall.getOverNo());
        if(pending.isEmpty())return;
        for(Prediction p:pending)p.score(p.getBucket().scoreAgainst(runs));
        predictions.saveAll(pending);
        Map<String,Object> event=leaderboard(completedBall.getMatchId());
        if(TransactionSynchronizationManager.isSynchronizationActive())TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){socket.event(completedBall.getMatchId(),event);}
        });
    }
    @Transactional(readOnly=true)
    public Map<String,Object> leaderboard(String matchId){
        Map<Long,ScoreTotal> totals=new HashMap<>();
        for(Prediction p:predictions.findByMatchIdAndScoredTrueOrderByCreatedAtAsc(matchId)){
            ScoreTotal old=totals.get(p.getUserId());
            totals.put(p.getUserId(),new ScoreTotal((old==null?0:old.points())+(p.getPoints()==null?0:p.getPoints()),
                    old==null?p.getCreatedAt():old.earliest()));
        }
        List<Map<String,Object>> rows=new ArrayList<>();
        totals.entrySet().stream().sorted(Comparator.<Map.Entry<Long,ScoreTotal>>comparingInt(e->e.getValue().points()).reversed().thenComparing(e->e.getValue().earliest()))
                .forEach(e->users.findById(e.getKey()).ifPresent(u->rows.add(Map.of("userId",u.getId(),"name",u.getName(),"points",e.getValue().points()))));
        return Map.of("type","leaderboard","matchId",matchId,"entries",rows);
    }
    private record ScoreTotal(int points,java.time.Instant earliest){}
    private PredictionView view(Prediction p){return new PredictionView(p.getId(),p.getMatchId(),p.getCycle(),p.getInnings(),p.getOverNo(),p.getBucket().wire(),p.getPoints(),p.isScored());}
    public record PredictionView(Long id,String matchId,int cycle,int innings,int over,String bucket,Integer points,boolean scored){}
}
