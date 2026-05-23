package com.platform.matchmaking.scheduler;

import com.platform.matchmaking.repository.MatchmakingRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
public class RequestExpiryScheduler {

    private final MatchmakingRequestRepository requestRepository;

    // Runs every hour — marks all pending requests whose expires_at has passed
    @Scheduled(fixedDelayString = "PT1H")
    @Transactional
    public void expirePendingRequests() {
        int expired = requestRepository.expirePendingRequests(OffsetDateTime.now());
        if (expired > 0) {
            log.info("Expired {} matchmaking request(s)", expired);
        }
    }
}
