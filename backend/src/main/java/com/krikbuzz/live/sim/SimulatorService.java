package com.krikbuzz.live.sim;
import com.krikbuzz.live.ball.*;
import com.krikbuzz.live.config.SimulatorProperties;
import com.krikbuzz.live.realtime.RealtimeFanout;
import com.krikbuzz.live.push.PushNotificationService;
import com.krikbuzz.live.summary.InningsSummaryService;
import com.krikbuzz.live.score.ScoreboardService;
import org.slf4j.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.concurrent.*;
import java.util.concurrent.locks.Lock;

@Service
public class SimulatorService {
    private static final Logger log=LoggerFactory.getLogger(SimulatorService.class);
    private static final String DEMO="demo";
    private static final String[] BATTERS={"Rohit Sharma","Virat Kohli","Shubman Gill","Suryakumar Yadav"};
    private static final String[] BOWLERS={"Pat Cummins","Mitchell Starc","Josh Hazlewood"};
    private final BallRepository repository; private final SimulatorProperties properties; private final RealtimeFanout socket; private final SimulatorSchedulerLease schedulerLease;
    private final MatchLockRegistry locks; private final com.krikbuzz.live.prediction.PredictionService predictionService;
    private final com.krikbuzz.live.ai.CommentaryService commentaryService; private final com.krikbuzz.live.score.ScoreboardService scoreboardService; private final PushNotificationService pushNotifications; private final InningsSummaryService summaries;
    public SimulatorService(BallRepository repository,SimulatorProperties properties,RealtimeFanout socket,SimulatorSchedulerLease schedulerLease,MatchLockRegistry locks,com.krikbuzz.live.prediction.PredictionService predictionService,com.krikbuzz.live.ai.CommentaryService commentaryService,com.krikbuzz.live.score.ScoreboardService scoreboardService,PushNotificationService pushNotifications,InningsSummaryService summaries){this.repository=repository;this.properties=properties;this.socket=socket;this.schedulerLease=schedulerLease;this.locks=locks;this.predictionService=predictionService;this.commentaryService=commentaryService;this.scoreboardService=scoreboardService;this.pushNotifications=pushNotifications;this.summaries=summaries;}
    @Scheduled(fixedDelay=3000,initialDelay=3000)
    public void scheduledDelivery(){if(properties.isEnabled())schedulerLease.runIfLeader(()->{try{generateNow(DEMO,1);}catch(RuntimeException e){log.error("Scheduled delivery failed for {}",DEMO,e);}});}
    @Transactional
    public int generateNow(String matchId,int count){
        if(count<1||count>20)throw new IllegalArgumentException("count must be between 1 and 20");
        Lock lock=locks.lockFor(matchId); lock.lock();
        // Spring commits after this method returns. Keep the lock through commit so another
        // invocation cannot read an old max(seq) while this transaction is still uncommitted.
        try{return createDeliveries(matchId,count);}finally{locks.releaseAfterTransaction(lock);}
    }
    private int createDeliveries(String matchId,int count){
        for(int i=0;i<count;i++)createNext(matchId);
        return count;
    }
    private void createNext(String matchId){
        Ball previous=repository.findTopByMatchIdOrderBySeqDesc(matchId).orElse(null);
        long seq=previous==null?1:previous.getSeq()+1;
        int cycle=previous==null?1:previous.getCycle(); int innings=previous==null?1:previous.getInnings();
        if(previous!=null && inningsComplete(matchId,cycle,innings)){
            if(innings==1) innings=2; else {cycle++;innings=1;}
        }
        int overNo=0,legalBallNo=0;
        if(previous!=null && previous.getCycle()==cycle && previous.getInnings()==innings){
            overNo=previous.getOverNo();legalBallNo=previous.getLegalBallNo();
            // Once six legal balls are complete, the next delivery (including a wide/no-ball) belongs to the next over.
            if(legalBallNo>=6){overNo++;legalBallNo=0;}
        }
        int[] event={0,1,2,3,4,5,6,7,8,9}; int outcome=event[ThreadLocalRandom.current().nextInt(event.length)];
        int bat=0,extras=0;String extraType=null;boolean legal=true,wicket=false;String wicketType=null;
        if(outcome==7){extraType="WIDE";extras=1;legal=false;}
        else if(outcome==8){extraType="NO_BALL";extras=1;legal=false;bat=ThreadLocalRandom.current().nextInt(0,3)*2;}
        else if(outcome==9){extraType="BYE";extras=1+ThreadLocalRandom.current().nextInt(3);}
        else {bat=outcome;if(outcome==0 && ThreadLocalRandom.current().nextInt(8)==0){wicket=true;wicketType="BOWLED";}}
        if(legal){legalBallNo++;if(legalBallNo>6){overNo++;legalBallNo=1;}}
        Ball ball=repository.saveAndFlush(new Ball(matchId,seq,cycle,innings,overNo,legalBallNo,
                BATTERS[ThreadLocalRandom.current().nextInt(BATTERS.length)],BOWLERS[ThreadLocalRandom.current().nextInt(BOWLERS.length)],
                bat,extraType,extras,legal,wicket,wicketType));
        boolean inningsEnded = inningsComplete(matchId, cycle, innings);
        int completedCycle = cycle;
        int completedInnings = innings;
        ScoreboardService.MatchScore scoreAtBall=scoreboardService.score(matchId);
        if(TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){socket.ball(ball);commentaryService.enqueue(ball,scoreAtBall);pushNotifications.notifyWicket(ball.getMatchId(),ball);if(inningsEnded)summaries.generateAsync(matchId,completedCycle,completedInnings);}
        });
        predictionService.scoreCompletedOver(ball);
    }
    private boolean inningsComplete(String matchId,int cycle,int innings){
        return repository.countByMatchIdAndCycleAndInningsAndLegalTrue(matchId,cycle,innings)>=120
                || repository.countByMatchIdAndCycleAndInningsAndWicketTrue(matchId,cycle,innings)>=10;
    }
}
