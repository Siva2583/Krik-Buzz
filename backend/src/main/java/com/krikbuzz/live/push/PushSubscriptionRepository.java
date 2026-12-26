package com.krikbuzz.live.push;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {
    Optional<PushSubscription> findByEndpoint(String endpoint);
    List<PushSubscription> findByMatchId(String matchId);
    void deleteByUserIdAndEndpoint(Long userId, String endpoint);
    void deleteByEndpoint(String endpoint);
}
