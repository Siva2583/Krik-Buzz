package com.krikbuzz.live.ai;
import com.krikbuzz.live.ball.*;
import com.krikbuzz.live.realtime.BallWebSocketHandler;
import com.krikbuzz.live.score.ScoreboardService;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.Map;
import java.util.concurrent.Executor;

@Service
public class CommentaryService {
 private static final Logger log=LoggerFactory.getLogger(CommentaryService.class);
 private final Executor executor;private final GroqClient groq;private final BallRepository balls;private final TransactionTemplate transactions;private final BallWebSocketHandler socket;
 public CommentaryService(@Qualifier("commentaryExecutor")Executor executor,GroqClient groq,BallRepository balls,
   org.springframework.transaction.PlatformTransactionManager tx,BallWebSocketHandler socket){this.executor=executor;this.groq=groq;this.balls=balls;this.transactions=new TransactionTemplate(tx);this.socket=socket;}
 public void enqueue(Ball ball,ScoreboardService.MatchScore scoreAtBall){
  try{executor.execute(()->generateAndPersist(ball,scoreAtBall));}
  catch(java.util.concurrent.RejectedExecutionException e){log.warn("Commentary queue full; scheduling fallback for seq {}",ball.getSeq());java.util.concurrent.ForkJoinPool.commonPool().execute(()->persist(ball,fallback(ball)));}
 }
 private void generateAndPersist(Ball ball,ScoreboardService.MatchScore score){
  String line;
  try{
   String fields="matchId="+ball.getMatchId()+", seq="+ball.getSeq()+", innings="+ball.getInnings()+", over="+ball.getOverNo()+"."+ball.getLegalBallNo()+
    ", batter="+ball.getBatter()+", bowler="+ball.getBowler()+", runsBat="+ball.getRunsBat()+", extraType="+ball.getExtraType()+
    ", extraRuns="+ball.getExtraRuns()+", wicket="+ball.isWicket()+", wicketType="+ball.getWicketType()+
    "; score after this ball: runs="+score.runs()+", wickets="+score.wickets()+", overs="+score.overs()+", runRate="+String.format(java.util.Locale.ROOT,"%.2f",score.runRate());
   line=groq.complete("You write exactly one short, factual cricket commentary sentence. Use only the supplied delivery fields and score. Do not invent facts or add unsupported player details.",fields,0.2,80);
   line=line.replaceAll("\\s+"," ").trim();int end=line.indexOf(". ");if(end>0)line=line.substring(0,end+1);if(line.length()>450)line=line.substring(0,450);
   if(line.isBlank())throw new IllegalStateException("Empty commentary");
  }catch(Exception e){log.warn("AI commentary failed for seq {}; using deterministic fallback",ball.getSeq(),e);line=fallback(ball);}
  persist(ball,line);
 }
 private String fallback(Ball b){
  if(Boolean.TRUE.equals(b.isWicket()))return "WICKET! "+b.getBatter()+" is out.";
  if("WIDE".equals(b.getExtraType()))return "Wide ball; an extra run for the batting side.";
  if("NO_BALL".equals(b.getExtraType()))return "No-ball; the delivery does not count.";
  int runs=b.getRunsBat()+b.getExtraRuns();
  if(b.getRunsBat()==6)return "SIX! "+b.getBatter()+" clears the boundary.";
  if(b.getRunsBat()==4)return "FOUR! "+b.getBatter()+" finds the boundary.";
  if(runs==0)return b.getBatter()+" keeps the strike moving with a dot ball.";
  return b.getBatter()+" adds "+runs+(runs==1?" run.":" runs.");
 }
 private void persist(Ball ball,String line){
  transactions.executeWithoutResult(status->{Ball stored=balls.findById(ball.getId()).orElse(null);if(stored!=null){stored.setCommentary(line);balls.save(stored);}});
  socket.broadcastEvent(ball.getMatchId(),Map.of("type","commentary","seq",ball.getSeq(),"commentary",line));
 }
}
