package com.krikbuzz.live.sim;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/** Single-instance per-match mutex shared by simulation and prediction boundary checks. */
@Component
public class MatchLockRegistry {
    private final ConcurrentHashMap<String,ReentrantLock> locks=new ConcurrentHashMap<>();
    public ReentrantLock lockFor(String matchId){return locks.computeIfAbsent(matchId,k->new ReentrantLock());}
    public void releaseAfterTransaction(ReentrantLock lock){
        if(TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
                @Override public void afterCompletion(int status){lock.unlock();}
            });
        else lock.unlock();
    }
}
