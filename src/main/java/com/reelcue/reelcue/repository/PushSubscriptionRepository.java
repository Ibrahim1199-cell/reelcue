package com.reelcue.reelcue.repository;

import com.reelcue.reelcue.entity.AppUser;
import com.reelcue.reelcue.entity.PushSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, Long> {
    List<PushSubscription> findByActiveTrue();
    List<PushSubscription> findByUserIdAndActiveTrue(Long userId);
    Optional<PushSubscription> findByEndpoint(String endpoint);

    @Query("SELECT DISTINCT p.user FROM PushSubscription p WHERE p.active = true")
    List<AppUser> findDistinctActiveUsers();
}