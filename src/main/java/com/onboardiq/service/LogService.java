package com.onboardiq.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.onboardiq.domain.EmailLog;
import com.onboardiq.domain.SendStatus;
import com.onboardiq.domain.UserStatus;
import com.onboardiq.dto.LogResponse;
import com.onboardiq.dto.StatsResponse;
import com.onboardiq.repository.EmailLogRepository;
import com.onboardiq.repository.UserRepository;

/** Read side for the send log and the overview counts. */
@Service
public class LogService {

    private final EmailLogRepository logRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public LogService(EmailLogRepository logRepository, UserRepository userRepository, Clock clock) {
        this.logRepository = logRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<LogResponse> list(SendStatus status) {
        List<EmailLog> logs = status == null
                ? logRepository.findAllNewestFirst()
                : logRepository.findByStatusNewestFirst(status);
        return logs.stream().map(l -> LogResponse.from(l, clock.getZone())).toList();
    }

    @Transactional(readOnly = true)
    public StatsResponse stats() {
        Map<UserStatus, Long> byStatus = new EnumMap<>(UserStatus.class);
        for (UserStatus s : UserStatus.values()) {
            byStatus.put(s, userRepository.countByStatus(s));
        }
        Instant startOfToday = LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant();
        long sent = logRepository.countByStatusAndSentAtGreaterThanEqual(SendStatus.SENT, startOfToday);
        long failed = logRepository.countByStatusAndSentAtGreaterThanEqual(SendStatus.FAILED, startOfToday);
        return new StatsResponse(byStatus, sent, failed);
    }
}
