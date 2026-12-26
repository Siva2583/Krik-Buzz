package com.krikbuzz.live.push;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "push_subscriptions")
public class PushSubscription {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;
    @Column(nullable = false, unique = true, length = 2048)
    private String endpoint;
    @Column(nullable = false, length = 256)
    private String p256dh;
    @Column(name = "auth_secret", nullable = false, length = 256)
    private String authSecret;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PushSubscription() {
    }

    public PushSubscription(Long userId, String matchId, String endpoint, String p256dh, String authSecret) {
        this.userId = userId;
        this.matchId = matchId;
        this.endpoint = endpoint;
        this.p256dh = p256dh;
        this.authSecret = authSecret;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public String getMatchId() { return matchId; }
    public String getEndpoint() { return endpoint; }
    public String getP256dh() { return p256dh; }
    public String getAuthSecret() { return authSecret; }
    public void update(String matchId, String p256dh, String authSecret) { this.matchId = matchId; this.p256dh = p256dh; this.authSecret = authSecret; }
}
