package com.krikbuzz.live.push;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ball.Ball;
import com.krikbuzz.live.user.AppUser;
import com.krikbuzz.live.user.UserRepository;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import nl.martijndwars.webpush.Utils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.net.URI;
import java.security.Security;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Service
public class PushNotificationService {
    private static final Logger log = LoggerFactory.getLogger(PushNotificationService.class);
    private final PushSubscriptionRepository subscriptions;
    private final UserRepository users;
    private final ObjectMapper mapper;
    private final String publicKey;
    private final String privateKey;
    private final String subject;

    public PushNotificationService(PushSubscriptionRepository subscriptions, UserRepository users, ObjectMapper mapper,
            @Value("${VAPID_PUBLIC_KEY:}") String publicKey,
            @Value("${VAPID_PRIVATE_KEY:}") String privateKey,
            @Value("${VAPID_SUBJECT:mailto:admin@krikbuzz.live}") String subject) {
        this.subscriptions = subscriptions;
        this.users = users;
        this.mapper = mapper;
        this.publicKey = publicKey;
        this.privateKey = privateKey;
        this.subject = subject;
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) Security.addProvider(new BouncyCastleProvider());
    }

    public Map<String, String> publicKey() {
        if (publicKey.isBlank() || privateKey.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Push notifications are not configured");
        return Map.of("publicKey", publicKey);
    }

    @Transactional
    public void subscribe(String email, SubscriptionRequest request) {
        if (publicKey.isBlank() || privateKey.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Push notifications are not configured");
        Long userId = users.findByEmailIgnoreCase(email).map(AppUser::getId).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));
        if (!"demo".equals(request.matchId())) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found");
        URI endpoint;
        try { endpoint = URI.create(request.endpoint()); }
        catch (IllegalArgumentException exception) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid push endpoint"); }
        String host = endpoint.getHost() == null ? "" : endpoint.getHost().toLowerCase(java.util.Locale.ROOT);
        boolean trustedPushHost = host.equals("fcm.googleapis.com") || host.equals("web.push.apple.com") || host.endsWith(".push.services.mozilla.com") || host.endsWith(".notify.windows.com");
        if (!"https".equalsIgnoreCase(endpoint.getScheme()) || !trustedPushHost || endpoint.getUserInfo() != null || endpoint.getPort() != -1 && endpoint.getPort() != 443) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Push endpoint must use a supported secure browser push service");
        }
        PushSubscription existing = subscriptions.findByEndpoint(request.endpoint()).orElse(null);
        if (existing != null && !existing.getUserId().equals(userId)) throw new ResponseStatusException(HttpStatus.CONFLICT, "Push endpoint is already registered");
        if (existing != null) existing.update(request.matchId(), request.p256dh(), request.auth());
        else subscriptions.save(new PushSubscription(userId, request.matchId(), request.endpoint(), request.p256dh(), request.auth()));
    }

    @Transactional
    public void unsubscribe(String email, String endpoint) {
        Long userId = users.findByEmailIgnoreCase(email).map(AppUser::getId).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown user"));
        subscriptions.deleteByUserIdAndEndpoint(userId, endpoint);
    }

    public void notifyWicket(String matchId, Ball ball) {
        if (publicKey.isBlank() || privateKey.isBlank() || !Boolean.TRUE.equals(ball.isWicket())) return;
        CompletableFuture.runAsync(() -> notifySubscribers(matchId, ball));
    }

    private void notifySubscribers(String matchId, Ball ball) {
        List<PushSubscription> targets = subscriptions.findByMatchId(matchId);
        String title = "WICKET · India vs Australia";
        String body = "Wicket: " + ball.getBatter() + " is out" + (ball.getWicketType() == null ? "." : " (" + ball.getWicketType().toLowerCase(java.util.Locale.ROOT) + ").");
        String payload;
        try { payload = mapper.writeValueAsString(Map.of("title", title, "body", body, "tag", "krikbuzz-wicket-" + ball.getSeq(), "url", "/")); }
        catch (Exception exception) { log.error("Could not serialize wicket push for seq {}", ball.getSeq(), exception); return; }
        for (PushSubscription target : targets) CompletableFuture.runAsync(() -> send(target, payload));
    }

    private void send(PushSubscription target, String payload) {
        try {
            PushService service = new PushService();
            service.setSubject(subject);
            service.setPublicKey(Utils.loadPublicKey(toStandardBase64(publicKey)));
            service.setPrivateKey(Utils.loadPrivateKey(toStandardBase64(privateKey)));
            Notification notification = new Notification(target.getEndpoint(), Utils.loadPublicKey(toStandardBase64(target.getP256dh())), Base64.getUrlDecoder().decode(target.getAuthSecret()), payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            service.send(notification);
        } catch (Exception exception) {
            log.warn("Wicket push failed for subscription {} ({})", target.getId(), exception.getClass().getSimpleName());
        }
    }

    private String toStandardBase64(String value) {
        String standard = value.replace('-', '+').replace('_', '/');
        return standard + "=".repeat((4 - standard.length() % 4) % 4);
    }

    public record SubscriptionRequest(String endpoint, String p256dh, String auth, String matchId) {
    }
}
