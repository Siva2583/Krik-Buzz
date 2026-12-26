package com.krikbuzz.live.moderation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ChatModerator {
    private static final Logger log = LoggerFactory.getLogger(ChatModerator.class);
    private static final List<String> BLOCK_TERMS = List.of("kill yourself", "go die", "nigger", "faggot", "rape you");

    private final String apiKey;
    private final ObjectMapper mapper;
    private final HttpClient client;

    public ChatModerator(@Value("${GROQ_API_KEY:}") String apiKey, ObjectMapper mapper) {
        this.apiKey = apiKey;
        this.mapper = mapper;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    }

    public boolean allowed(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        for (String term : BLOCK_TERMS) {
            if (lower.contains(term)) {
                return false;
            }
        }
        if (apiKey == null || apiKey.isBlank()) {
            return true;
        }
        try {
            String prompt = "Classify this fan message for abusive, hateful, threatening, or sexually harassing content. "
                    + "Return only JSON with a decision field whose value is allow or block. Message: " + message;
            Map<String, Object> payload = Map.of(
                    "model", "openai/gpt-oss-20b",
                    "temperature", 0.1,
                    "max_completion_tokens", 160,
                    "reasoning_effort", "low",
                    "messages", List.of(Map.of("role", "user", "content", prompt))
            );
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                    .timeout(Duration.ofSeconds(4))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Groq moderation returned HTTP {}; blocking message because moderation is unavailable", response.statusCode());
                return false;
            }
            JsonNode root = mapper.readTree(response.body());
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            JsonNode decision = mapper.readTree(content);
            return !"block".equalsIgnoreCase(decision.path("decision").asText(""));
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Groq moderation unavailable; blocking message ({})", ex.getClass().getSimpleName());
            return false;
        }
    }
}
