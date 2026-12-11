package com.onboardiq.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.onboardiq.domain.User;
import com.onboardiq.domain.UserStatus;
import com.onboardiq.dto.CreateUserRequest;
import com.onboardiq.dto.LogResponse;
import com.onboardiq.dto.UserDetailResponse;
import com.onboardiq.dto.UserResponse;
import com.onboardiq.exception.BadRequestException;
import com.onboardiq.exception.ConflictException;
import com.onboardiq.exception.NotFoundException;
import com.onboardiq.repository.EmailLogRepository;
import com.onboardiq.repository.UserRepository;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final EmailLogRepository logRepository;
    private final Clock clock;

    public UserService(UserRepository userRepository, EmailLogRepository logRepository, Clock clock) {
        this.userRepository = userRepository;
        this.logRepository = logRepository;
        this.clock = clock;
    }

    /** Onboarding day = (today - signup date) + 1. Day 1 is the signup day; below 1 means a future signup. */
    public static long currentDay(LocalDate signupDate, LocalDate today) {
        return ChronoUnit.DAYS.between(signupDate, today) + 1;
    }

    @Transactional
    public UserResponse create(CreateUserRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Email already exists");
        }
        LocalDate today = LocalDate.now(clock);
        if (request.signupDate().isAfter(today)) {
            throw new BadRequestException("Signup date cannot be in the future");
        }
        User user = userRepository.save(
                new User(request.name().trim(), email, blankToNull(request.role()), request.signupDate()));
        return toResponse(user, today);
    }

    @Transactional(readOnly = true)
    public List<UserResponse> list(UserStatus status) {
        LocalDate today = LocalDate.now(clock);
        List<User> users = status == null
                ? userRepository.findAllByOrderByIdDesc()
                : userRepository.findByStatusOrderByIdDesc(status);
        return users.stream().map(u -> toResponse(u, today)).toList();
    }

    @Transactional(readOnly = true)
    public UserDetailResponse get(Long id) {
        User user = find(id);
        ZoneId zone = clock.getZone();
        List<LogResponse> history = logRepository.findByUser_IdOrderByDayNumberAsc(id).stream()
                .map(l -> LogResponse.from(l, zone))
                .toList();
        return new UserDetailResponse(toResponse(user, LocalDate.now(clock)), history);
    }

    /** Pause or reactivate. COMPLETED is set only by the job, never by hand. */
    @Transactional
    public UserResponse updateStatus(Long id, UserStatus status) {
        if (status != UserStatus.ACTIVE && status != UserStatus.PAUSED) {
            throw new BadRequestException("Status must be ACTIVE or PAUSED");
        }
        User user = find(id);
        user.setStatus(status);
        return toResponse(user, LocalDate.now(clock));
    }

    /** Deletes the user and their send history. */
    @Transactional
    public void delete(Long id) {
        User user = find(id);
        logRepository.deleteByUserId(id);
        userRepository.delete(user);
    }

    private User find(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("User " + id + " not found"));
    }

    private UserResponse toResponse(User user, LocalDate today) {
        return UserResponse.from(user, currentDay(user.getSignupDate(), today), clock.getZone());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
