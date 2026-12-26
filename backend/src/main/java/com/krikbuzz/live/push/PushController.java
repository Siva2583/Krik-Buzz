package com.krikbuzz.live.push;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/push")
public class PushController {
    private final PushNotificationService service;

    public PushController(PushNotificationService service) {
        this.service = service;
    }

    @GetMapping("/public-key")
    public Map<String, String> publicKey() {
        return service.publicKey();
    }

    @PostMapping("/subscriptions")
    public Map<String, String> subscribe(@Valid @RequestBody SubscriptionBody body, Authentication authentication) {
        service.subscribe(authentication.getName(), new PushNotificationService.SubscriptionRequest(body.endpoint(), body.p256dh(), body.auth(), body.matchId()));
        return Map.of("status", "subscribed");
    }

    @DeleteMapping("/subscriptions")
    public Map<String, String> unsubscribe(@Valid @RequestBody EndpointBody body, Authentication authentication) {
        service.unsubscribe(authentication.getName(), body.endpoint());
        return Map.of("status", "unsubscribed");
    }

    public record SubscriptionBody(@NotBlank @Size(max = 2048) String endpoint, @NotBlank @Size(max = 256) String p256dh, @NotBlank @Size(max = 256) String auth, @NotBlank String matchId) {
    }

    public record EndpointBody(@NotBlank @Size(max = 2048) String endpoint) {
    }
}
