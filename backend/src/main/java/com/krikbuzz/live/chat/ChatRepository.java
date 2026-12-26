package com.krikbuzz.live.chat;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ChatRepository extends JpaRepository<ChatMessage,Long>{List<ChatMessage> findTop50ByMatchIdOrderByCreatedAtDesc(String matchId);}
