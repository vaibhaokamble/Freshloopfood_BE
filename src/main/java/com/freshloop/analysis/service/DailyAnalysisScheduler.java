package com.freshloop.analysis.service;

import com.freshloop.settings.repository.StoreRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class DailyAnalysisScheduler {
    private final StoreRepository storeRepository;
    private final AnalysisService analysisService;
    private final Clock clock;

    @Scheduled(cron = "0 * * * * *")
    public void runScheduledAnalysisIfDue() {
        for (var store : storeRepository.findAllByOrderByCreatedAtAscIdAsc()) {
            var localTime = LocalDateTime.ofInstant(clock.instant(), ZoneId.of(store.getTimezone()));
            if (localTime.getHour() == 6 && localTime.getMinute() == 0) {
                if (analysisService.runScheduled(store.getId()))
                    log.info("Daily analysis completed for store {} on {}", store.getId(), localTime.toLocalDate());
            }
        }
    }
}
