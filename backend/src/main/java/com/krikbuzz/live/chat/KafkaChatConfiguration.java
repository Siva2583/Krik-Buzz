package com.krikbuzz.live.chat;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
@ConditionalOnProperty(name = "app.kafka.chat-enabled", havingValue = "true")
public class KafkaChatConfiguration {
    @Bean
    NewTopic publicChatTopic() {
        return TopicBuilder.name(KafkaPublicChatEventPublisher.TOPIC).partitions(6).replicas(1).build();
    }
}
