package com.krikbuzz.live.realtime;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ball.*;
import org.slf4j.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class BallWebSocketHandler extends AbstractWebSocketHandler {
    private static final Logger log=LoggerFactory.getLogger(BallWebSocketHandler.class);
    private static final int MAX_QUEUED=256;
    private final BallRepository repository; private final ObjectMapper mapper;
    private final ConcurrentMap<String,ClientState> clients=new ConcurrentHashMap<>();
    public BallWebSocketHandler(BallRepository repository,ObjectMapper mapper){this.repository=repository;this.mapper=mapper;}
    @Override public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Map<String,String> query=query(session.getUri()); String match=query.get("matchId");
        if(match==null||match.isBlank()||match.length()>64){session.close(CloseStatus.BAD_DATA);return;}
        long since;
        try{since=Long.parseLong(query.getOrDefault("since","0"));if(since<0)throw new NumberFormatException();}
        catch(NumberFormatException e){session.close(CloseStatus.BAD_DATA);return;}
        ClientState state=new ClientState(session,match);clients.put(session.getId(),state);
        List<Ball> replay;
        try{replay=repository.findByMatchIdAndSeqGreaterThanOrderBySeqAsc(match,since);}
        catch(RuntimeException e){clients.remove(session.getId());session.close(CloseStatus.SERVER_ERROR);throw e;}
        synchronized(state){
            for(Ball ball:replay) state.enqueue(ballMessage(ball));
            state.lastSeq=replay.isEmpty()?since:replay.get(replay.size()-1).getSeq();
            state.catchingUp=false;
            while(!state.buffer.isEmpty()){
                Ball pending=state.buffer.pollFirst();
                if(pending.getSeq()>state.lastSeq){state.enqueue(ballMessage(pending));state.lastSeq=pending.getSeq();}
            }
        }
        state.startSender();
    }
    public void broadcastBall(Ball ball){
        final String json;
        try{json=mapper.writeValueAsString(Map.of("type","ball","seq",ball.getSeq(),"ball",ball));}
        catch(Exception e){log.error("Cannot serialize ball seq {}",ball.getSeq(),e);return;}
        for(ClientState state:clients.values()) if(state.matchId.equals(ball.getMatchId())){
            synchronized(state){
                if(!state.session.isOpen())continue;
                if(state.catchingUp){state.buffer.addLast(ball);if(state.buffer.size()>MAX_QUEUED){state.closeSlow();}continue;}
                if(ball.getSeq()>state.lastSeq){state.enqueue(json);state.lastSeq=ball.getSeq();}
            }
        }
    }
    @Override protected void handlePongMessage(WebSocketSession session,PongMessage message){ClientState state=clients.get(session.getId());if(state!=null)state.lastPong=System.currentTimeMillis();}
    @Override public void afterConnectionClosed(WebSocketSession session,CloseStatus status){ClientState c=clients.remove(session.getId());if(c!=null)c.stop();}
    @Override public void handleTransportError(WebSocketSession session,Throwable exception){log.debug("WebSocket transport error for {}",session.getId(),exception);try{session.close(CloseStatus.SERVER_ERROR);}catch(Exception ignored){}}
    @Scheduled(fixedDelay=25000)
    public void heartbeat(){for(ClientState s:clients.values())if(s.session.isOpen())try{synchronized(s.session){s.session.sendMessage(new PingMessage());}}catch(Exception e){s.closeSlow();}}
    private String ballMessage(Ball ball)throws Exception{return mapper.writeValueAsString(Map.of("type","ball","seq",ball.getSeq(),"ball",ball));}
    private static Map<String,String> query(URI uri){Map<String,String> result=new HashMap<>();if(uri==null||uri.getRawQuery()==null)return result;for(String part:uri.getRawQuery().split("&")){String[] kv=part.split("=",2);result.put(kv[0],kv.length>1?kv[1]:"");}return result;}
    private final class ClientState {
        final WebSocketSession session;final String matchId;final ArrayBlockingQueue<String> queue=new ArrayBlockingQueue<>(MAX_QUEUED);
        final ArrayDeque<Ball> buffer=new ArrayDeque<>();final AtomicBoolean sending=new AtomicBoolean();volatile boolean catchingUp=true;volatile long lastSeq;volatile long lastPong=System.currentTimeMillis();
        ClientState(WebSocketSession s,String m){session=s;matchId=m;}
        void enqueue(String json){if(!queue.offer(json))closeSlow();else startSender();}
        void startSender(){if(sending.compareAndSet(false,true))SENDER.execute(()->{try{String msg;while(session.isOpen()&&(msg=queue.poll())!=null)synchronized(session){session.sendMessage(new TextMessage(msg));}}catch(Exception e){log.debug("Unable to send queued WS frame",e);closeSlow();}finally{sending.set(false);if(!queue.isEmpty()&&session.isOpen())startSender();}});}
        void closeSlow(){clients.remove(session.getId());stop();try{if(session.isOpen())session.close(CloseStatus.SESSION_NOT_RELIABLE);}catch(Exception ignored){}}
        void stop(){queue.clear();buffer.clear();}
    }
    private static final ExecutorService SENDER=Executors.newCachedThreadPool(r->{Thread t=new Thread(r,"krikbuzz-ws-sender");t.setDaemon(true);return t;});
}
