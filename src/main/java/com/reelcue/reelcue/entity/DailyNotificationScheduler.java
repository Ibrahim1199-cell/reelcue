package com.reelcue.reelcue.service;

import com.reelcue.reelcue.entity.AppUser;
import com.reelcue.reelcue.repository.PushSubscriptionRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class DailyNotificationScheduler {

    private final PushSubscriptionRepository subscriptionRepository;
    private final SelectorService selectorService;
    private final WebPushService webPushService;

    private static final ZoneId BAKU_ZONE = ZoneId.of("Asia/Baku");

    private LocalDate scheduledDate;
    private LocalTime targetTime;
    private boolean sentToday = false;

    public DailyNotificationScheduler(
            PushSubscriptionRepository subscriptionRepository,
            SelectorService selectorService,
            WebPushService webPushService) {
        this.subscriptionRepository = subscriptionRepository;
        this.selectorService = selectorService;
        this.webPushService = webPushService;
        planNextTime();
    }

    private void planNextTime() {
        this.scheduledDate = LocalDate.now(BAKU_ZONE);
        // 10:00 - 22:00 arası təsadüfi saat və dəqiqə
        int hour = ThreadLocalRandom.current().nextInt(10, 22);
        int minute = ThreadLocalRandom.current().nextInt(0, 60);
        this.targetTime = LocalTime.of(hour, minute);
        this.sentToday = false;
    }

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Baku")
    public void checkAndNotify() {
        LocalDate today = LocalDate.now(BAKU_ZONE);
        LocalTime now = LocalTime.now(BAKU_ZONE);

        if (!today.equals(scheduledDate)) {
            planNextTime();
        }

        if (!sentToday && !now.isBefore(targetTime)) {
            sentToday = true;
            sendToAllActiveUsers();
        }
    }

    private void sendToAllActiveUsers() {
        var activeUsers = subscriptionRepository.findDistinctActiveUsers();
        for (AppUser user : activeUsers) {
            var resultOpt = selectorService.pickScheduledMovie(user);
            if (resultOpt.isEmpty()) {
                continue;
            }
            var result = resultOpt.get();
            webPushService.sendMovieNotification(
                    user,
                    result.movie(),
                    result.history().getReason()
            );
        }
    }
}