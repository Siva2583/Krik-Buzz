package com.krikbuzz.live.chat;

public interface PublicChatEventPublisher {
    void publish(ChatService.ChatView message);
}
