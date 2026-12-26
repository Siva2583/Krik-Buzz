package com.krikbuzz.live.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaPublicChatEventPublisherTest {
    @Test
    void publishesPublicChatUsingMatchAsPartitionKey() {
        @SuppressWarnings("unchecked") KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
        when(kafka.send(eq(KafkaPublicChatEventPublisher.TOPIC), eq("demo"), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        KafkaPublicChatEventPublisher publisher = new KafkaPublicChatEventPublisher(kafka, new ObjectMapper().findAndRegisterModules());
        ChatService.ChatView view = new ChatService.ChatView(7L, "demo", 3L, "Fan", "Six!", Instant.parse("2026-12-21T08:00:00Z"));

        publisher.publish(view);

        verify(kafka).send(eq(KafkaPublicChatEventPublisher.TOPIC), eq("demo"), anyString());
    }
}
