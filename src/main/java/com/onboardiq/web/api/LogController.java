package com.onboardiq.web.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.onboardiq.domain.SendStatus;
import com.onboardiq.dto.LogResponse;
import com.onboardiq.dto.StatsResponse;
import com.onboardiq.service.LogService;

@RestController
public class LogController {

    private final LogService logService;

    public LogController(LogService logService) {
        this.logService = logService;
    }

    /** Send log, newest first, optionally filtered: /api/logs?status=FAILED */
    @GetMapping("/api/logs")
    public List<LogResponse> list(@RequestParam(required = false) SendStatus status) {
        return logService.list(status);
    }

    /** Users by status, sends today, failures today. */
    @GetMapping("/api/stats")
    public StatsResponse stats() {
        return logService.stats();
    }
}
