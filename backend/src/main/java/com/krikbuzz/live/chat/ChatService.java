package com.krikbuzz.live.chat;
import com.krikbuzz.live.moderation.ChatModerator;
import com.krikbuzz.live.realtime.RealtimeFanout;
import com.krikbuzz.live.user.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@Service
public class ChatService {
 private final ChatRepository chats;private final UserRepository users;private final SlidingWindowRateLimiter limiter;private final ChatModerator moderator;private final RealtimeFanout socket;private final PublicChatEventPublisher chatEvents;
 public ChatService(ChatRepository c,UserRepository u,SlidingWindowRateLimiter l,ChatModerator m,RealtimeFanout s,PublicChatEventPublisher chatEvents){chats=c;users=u;limiter=l;moderator=m;socket=s;this.chatEvents=chatEvents;}
 @Transactional
 public ChatView send(String email,String matchId,String rawText){
  AppUser user=users.findByEmailIgnoreCase(email).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Unknown user"));
  if(!limiter.allow(user.getId()))throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Chat limit is 5 messages per 10 seconds");
  String text=rawText==null?"":rawText.trim();
  if(text.isEmpty())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Message cannot be empty");
  if(text.length()>300)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Message must be at most 300 characters");
  if(!moderator.allowed(text))throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Message was blocked by moderation");
  ChatMessage saved=chats.saveAndFlush(new ChatMessage(user.getId(),matchId,text));
  ChatView result=new ChatView(saved.getId(),matchId,user.getId(),user.getName(),text,saved.getCreatedAt());
  if(TransactionSynchronizationManager.isSynchronizationActive())TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
   @Override public void afterCommit(){socket.event(matchId,Map.of("type","chat","message",result));chatEvents.publish(result);}
  });
  return result;
 }
 @Transactional(readOnly=true)
 public List<ChatView> recent(String matchId){List<ChatMessage> data=chats.findTop50ByMatchIdOrderByCreatedAtDesc(matchId);Collections.reverse(data);
  Map<Long,AppUser> byId=new HashMap<>();for(ChatMessage m:data)users.findById(m.getUserId()).ifPresent(u->byId.put(u.getId(),u));
  return data.stream().map(m->{AppUser u=byId.get(m.getUserId());return new ChatView(m.getId(),m.getMatchId(),m.getUserId(),u==null?"Fan":u.getName(),m.getText(),m.getCreatedAt());}).toList();
 }
 public record ChatView(Long id,String matchId,Long userId,String name,String text,java.time.Instant createdAt){}
}
