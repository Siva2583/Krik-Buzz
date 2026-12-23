package com.krikbuzz.live.chat;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="chat_messages")
public class ChatMessage {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(name="user_id",nullable=false) private Long userId;
 @Column(name="match_id",nullable=false,length=64) private String matchId;
 @Column(nullable=false,length=300) private String text;
 @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
 protected ChatMessage(){}
 public ChatMessage(Long userId,String matchId,String text){this.userId=userId;this.matchId=matchId;this.text=text;}
 @PrePersist void created(){if(createdAt==null)createdAt=Instant.now();}
 public Long getId(){return id;}public Long getUserId(){return userId;}public String getMatchId(){return matchId;}public String getText(){return text;}public Instant getCreatedAt(){return createdAt;}
}
