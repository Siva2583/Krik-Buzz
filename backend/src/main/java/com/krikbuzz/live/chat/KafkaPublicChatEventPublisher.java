package com.krikbuzz.live.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.kafka.chat-enabled", havingValue = "true")
public class KafkaPublicChatEventPublisher implements PublicChatEventPublisher {
    public static final String TOPIC = "krikbuzz.public-chat";
    private static final Logger log = LoggerFactory.getLogger(KafkaPublicChatEventPublisher.class);
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;

    public KafkaPublicChatEventPublisher(KafkaTemplate<String, String> kafka, ObjectMapper mapper) {
        this.kafka = kafka;
        this.mapper = mapper;
    }

    @Override
    public void publish(ChatService.ChatView message) {
        try {
            String payload = mapper.writeValueAsString(message);
            kafka.send(TOPIC, message.matchId(), payload).whenComplete((result, error) -> {
                if (error != null) log.error("Public chat event publish failed for message {}", message.id(), error);
            });
        } catch (JsonProcessingException | RuntimeException exception) {
            log.error("Public chat event serialization or publish failed for message {}", message.id(), exception);
        }
    }
}
