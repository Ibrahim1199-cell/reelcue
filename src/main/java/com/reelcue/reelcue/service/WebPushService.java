package com.reelcue.reelcue.service;

import com.reelcue.reelcue.entity.AppUser;
import com.reelcue.reelcue.entity.Movie;
import com.reelcue.reelcue.entity.PushSubscription;
import com.reelcue.reelcue.entity.SuggestionReason;
import com.reelcue.reelcue.repository.PushSubscriptionRepository;
import jakarta.annotation.PostConstruct;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.Security;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class WebPushService {

    private static final Logger log = LoggerFactory.getLogger(WebPushService.class);

    private final PushSubscriptionRepository subscriptionRepository;
    private final ObjectMapper objectMapper;

    @Value("${vapid.public-key}")
    private String publicKey;

    @Value("${vapid.private-key}")
    private String privateKey;

    @Value("${vapid.subject}")
    private String subject;

    private PushService pushService;

    public WebPushService(PushSubscriptionRepository subscriptionRepository, ObjectMapper objectMapper) {
        this.subscriptionRepository = subscriptionRepository;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() throws Exception {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        this.pushService = new PushService(publicKey, privateKey, subject);
        log.info("WebPushService hazırlandı (VAPID subject: {})", subject);
    }

    public String getPublicKey() {
        return publicKey;
    }

    @Transactional
    public PushSubscription subscribe(AppUser user, String endpoint, String p256dh, String auth) {
        PushSubscription sub = subscriptionRepository.findByEndpoint(endpoint)
                .orElseGet(PushSubscription::new);
        sub.setUser(user);
        sub.setEndpoint(endpoint);
        sub.setP256dh(p256dh);
        sub.setAuth(auth);
        sub.setActive(true);
        return subscriptionRepository.save(sub);
    }

    @Transactional
    public boolean unsubscribe(String endpoint) {
        return subscriptionRepository.findByEndpoint(endpoint).map(sub -> {
            sub.setActive(false);
            subscriptionRepository.save(sub);
            return true;
        }).orElse(false);
    }

    public int sendMovieNotification(AppUser user, Movie movie, SuggestionReason reason) {
        boolean tr = "tr".equalsIgnoreCase(user.getPreferredLanguage());
        String title = switch (reason) {
            case INACTIVITY -> (tr ? "Film zamanı: " : "Movie time: ") + movie.getTitle();
            case RANDOM -> (tr ? "Bu akşam için öneri: " : "Tonight's pick: ") + movie.getTitle();
            case MANUAL -> movie.getTitle();
            default -> "ReelCue: " + movie.getTitle();
        };

        String body = (movie.getYear() != null ? movie.getYear() + " • " : "")
                + (movie.getRuntimeMinutes() != null
                ? movie.getRuntimeMinutes() + (tr ? " dk" : " min")
                : (tr ? "İzleme listenden" : "From your watchlist"));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("body", body);
        payload.put("movieId", movie.getId());
        payload.put("url", "/?movieId=" + movie.getId());
        if (movie.getPosterUrl() != null) {
            payload.put("icon", movie.getPosterUrl());
        }

        List<PushSubscription> subs = subscriptionRepository.findByUserIdAndActiveTrue(user.getId());
        return broadcast(subs, payload);
    }

    public int sendTestNotification(AppUser userOrNull) {
        boolean tr = userOrNull != null && "tr".equalsIgnoreCase(userOrNull.getPreferredLanguage());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", "ReelCue Test");
        payload.put("body", tr ? "Web Push bildirimleri çalışıyor!" : "Web Push notifications are working!");
        payload.put("url", "/");

        List<PushSubscription> subs = (userOrNull != null)
                ? subscriptionRepository.findByUserIdAndActiveTrue(userOrNull.getId())
                : subscriptionRepository.findByActiveTrue();
        return broadcast(subs, payload);
    }

    private int broadcast(List<PushSubscription> activeSubs, Map<String, Object> payloadMap) {
        if (activeSubs.isEmpty()) {
            log.info("Aktiv push abunəliyi yoxdur.");
            return 0;
        }

        String jsonPayload;
        try {
            jsonPayload = objectMapper.writeValueAsString(payloadMap);
        } catch (Exception e) {
            throw new RuntimeException("Push payload JSON-a çevrilə bilmədi", e);
        }

        byte[] payloadBytes = jsonPayload.getBytes(StandardCharsets.UTF_8);
        int sentCount = 0;

        for (PushSubscription sub : activeSubs) {
            try {
                Notification notification = new Notification(
                        sub.getEndpoint(),
                        sub.getP256dh(),
                        sub.getAuth(),
                        payloadBytes
                );
                HttpResponse response = pushService.send(notification);
                int status = response.getStatusLine().getStatusCode();

                if (status >= 200 && status < 300) {
                    sentCount++;
                } else if (status == 404 || status == 410) {
                    log.info("Köhnəlmiş abunəlik deaktiv edilir (status {}): {}", status, sub.getId());
                    sub.setActive(false);
                    subscriptionRepository.save(sub);
                } else {
                    log.warn("Push göndərişi gözlənilməz status qaytardı: {}", status);
                }
            } catch (Exception e) {
                log.error("Push göndərilərkən xəta (sub id={}): {}", sub.getId(), e.getMessage());
            }
        }
        return sentCount;
    }
}