package com.onboardiq.service;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.onboardiq.domain.EmailTemplate;
import com.onboardiq.dto.TemplateRequest;
import com.onboardiq.dto.TemplateResponse;
import com.onboardiq.exception.ConflictException;
import com.onboardiq.exception.NotFoundException;
import com.onboardiq.repository.EmailTemplateRepository;

@Service
public class TemplateService {

    private final EmailTemplateRepository templateRepository;
    private final Clock clock;

    public TemplateService(EmailTemplateRepository templateRepository, Clock clock) {
        this.templateRepository = templateRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TemplateResponse> list() {
        return templateRepository.findAllByOrderByDayNumberAsc().stream()
                .map(t -> TemplateResponse.from(t, clock.getZone()))
                .toList();
    }

    @Transactional
    public TemplateResponse create(TemplateRequest request) {
        if (templateRepository.existsByDayNumber(request.dayNumber())) {
            throw new ConflictException("A template for day " + request.dayNumber() + " already exists");
        }
        EmailTemplate saved = templateRepository.save(new EmailTemplate(
                request.dayNumber(), request.subject().trim(), request.body(),
                request.active() == null || request.active()));
        return TemplateResponse.from(saved, clock.getZone());
    }

    @Transactional
    public TemplateResponse update(Long id, TemplateRequest request) {
        EmailTemplate template = templateRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Template " + id + " not found"));
        if (request.dayNumber() != template.getDayNumber()) {
            if (templateRepository.existsByDayNumber(request.dayNumber())) {
                throw new ConflictException("A template for day " + request.dayNumber() + " already exists");
            }
            template.setDayNumber(request.dayNumber());
        }
        template.setSubject(request.subject().trim());
        template.setBody(request.body());
        if (request.active() != null) {
            template.setActive(request.active());
        }
        templateRepository.flush(); // run @PreUpdate now so updatedAt in the response is fresh
        return TemplateResponse.from(template, clock.getZone());
    }
}
