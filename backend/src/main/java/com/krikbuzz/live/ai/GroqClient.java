package com.krikbuzz.live.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
public class GroqClient {
    private final String apiKey;
    private final ObjectMapper mapper;
    private final HttpClient http;

    public GroqClient(@Value("${GROQ_API_KEY:}") String apiKey, ObjectMapper mapper) {
        this.apiKey = apiKey;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String complete(String system, String user, double temperature, int maxTokens) throws Exception {
        if (!isConfigured()) {
            throw new IllegalStateException("GROQ_API_KEY is not configured for this process");
        }
        Map<String, Object> payload = Map.of(
                "model", "openai/gpt-oss-20b",
                "temperature", temperature,
                "max_completion_tokens", maxTokens,
                "reasoning_effort", "low",
                // GPT-OSS works best with its instructions included in a user message rather than a system role.
                "messages", List.of(Map.of("role", "user", "content", system + "\n\n" + user))
        );
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.groq.com/openai/v1/chat/completions"))
                .timeout(Duration.ofSeconds(8))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException("Groq returned HTTP " + response.statusCode() + ": " + errorDetail(response.body()));
        }
        JsonNode root = mapper.readTree(response.body());
        String content = root.path("choices").path(0).path("message").path("content").asText("").trim();
        if (content.isBlank()) {
            throw new IllegalStateException("Groq returned an empty completion");
        }
        return content;
    }

    private String errorDetail(String body) {
        try {
            String detail = mapper.readTree(body).path("error").path("message").asText("").trim();
            if (!detail.isBlank()) {
                return detail.length() <= 300 ? detail : detail.substring(0, 300);
            }
        } catch (Exception ignored) {
            // Fall back to a short response snippet if the provider didn't return JSON.
        }
        String safeBody = body == null ? "no response body" : body.replaceAll("\\s+", " ").trim();
        return safeBody.length() <= 300 ? safeBody : safeBody.substring(0, 300);
    }
}
