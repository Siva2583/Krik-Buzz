package com.krikbuzz.live.chat;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.kafka.chat-enabled", havingValue = "false", matchIfMissing = true)
public class LocalPublicChatEventPublisher implements PublicChatEventPublisher {
    @Override
    public void publish(ChatService.ChatView message) {
    }
}
