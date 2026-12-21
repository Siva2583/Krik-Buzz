package com.krikbuzz.live.sim;
import com.krikbuzz.live.ball.*;
import com.krikbuzz.live.config.SimulatorProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class SimulatorService {
    private static final Logger log=LoggerFactory.getLogger(SimulatorService.class);
    private static final String DEMO="demo";
    private static final String[] BATTERS={"Rohit Sharma","Virat Kohli","Shubman Gill","Suryakumar Yadav"};
    private static final String[] BOWLERS={"Pat Cummins","Mitchell Starc","Josh Hazlewood"};
    private final BallRepository repository; private final SimulatorProperties properties;
    private final ConcurrentHashMap<String,ReentrantLock> locks=new ConcurrentHashMap<>();
    public SimulatorService(BallRepository repository,SimulatorProperties properties){this.repository=repository;this.properties=properties;}

    @Scheduled(fixedDelay=3000,initialDelay=3000)
    public void scheduledDelivery(){
        if(!properties.isEnabled()) return;
        try {generateNow(DEMO,1);} catch(RuntimeException e){log.error("Scheduled delivery failed for match {}",DEMO,e);}
    }
    @Transactional
    public int generateNow(String matchId,int count){
        if(count<1||count>20) throw new IllegalArgumentException("count must be between 1 and 20");
        ReentrantLock lock=locks.computeIfAbsent(matchId,k->new ReentrantLock());
        lock.lock();
        try {
            for(int i=0;i<count;i++) createNext(matchId);
            return count;
        } finally {lock.unlock();}
    }
    private void createNext(String matchId){
        Ball previous=repository.findTopByMatchIdOrderBySeqDesc(matchId).orElse(null);
        long seq=previous==null?1:previous.getSeq()+1;
        int cycle=previous==null?1:previous.getCycle();
        int innings=previous==null?1:previous.getInnings();
        int legalBallNo=previous==null?0:previous.getLegalBallNo();
        int overNo=previous==null?0:previous.getOverNo();
        // Day 1 simulator v1: legal deliveries only. Day 2 expands extras/innings rules.
        legalBallNo++;
        if(legalBallNo>6){overNo++;legalBallNo=1;}
        int[] outcomes={0,1,1,2,3,4,6};
        int runs=outcomes[ThreadLocalRandom.current().nextInt(outcomes.length)];
        Ball ball=new Ball(matchId,seq,cycle,innings,overNo,legalBallNo,
                BATTERS[ThreadLocalRandom.current().nextInt(BATTERS.length)],
                BOWLERS[ThreadLocalRandom.current().nextInt(BOWLERS.length)],runs,null,0,true,false,null);
        repository.saveAndFlush(ball);
    }
}
