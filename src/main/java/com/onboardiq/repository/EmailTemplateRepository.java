package com.onboardiq.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import com.onboardiq.domain.EmailTemplate;

public interface EmailTemplateRepository extends JpaRepository<EmailTemplate, Long> {

    boolean existsByDayNumber(int dayNumber);

    List<EmailTemplate> findAllByOrderByDayNumberAsc();

    @Query("select t.dayNumber from EmailTemplate t where t.active = true order by t.dayNumber")
    List<Integer> findActiveDayNumbers();
}
