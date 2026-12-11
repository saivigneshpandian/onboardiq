package com.onboardiq.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.onboardiq.domain.User;
import com.onboardiq.domain.UserStatus;
import com.onboardiq.dto.CreateUserRequest;
import com.onboardiq.dto.UserResponse;
import com.onboardiq.exception.BadRequestException;
import com.onboardiq.exception.ConflictException;
import com.onboardiq.exception.NotFoundException;
import com.onboardiq.repository.EmailLogRepository;
import com.onboardiq.repository.UserRepository;

class UserServiceTest {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    // 2026-12-12 00:30 IST is still 2026-12-11 in UTC: "today" must follow the IST clock.
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-11T19:00:00Z"), IST);
    private final UserRepository users = mock(UserRepository.class);
    private final EmailLogRepository logs = mock(EmailLogRepository.class);
    private final UserService service = new UserService(users, logs, clock);

    @Test
    void currentDayIsTodayMinusSignupPlusOne() {
        LocalDate today = LocalDate.of(2026, 12, 12);
        assertThat(UserService.currentDay(today, today)).isEqualTo(1);
        assertThat(UserService.currentDay(today.minusDays(2), today)).isEqualTo(3);
        assertThat(UserService.currentDay(today.plusDays(1), today)).isEqualTo(0);
    }

    @Test
    void createNormalisesEmailAndComputesDayInIst() {
        when(users.existsByEmailIgnoreCase("asha@example.com")).thenReturn(false);
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse created = service.create(new CreateUserRequest(
                " Asha Rao ", " Asha@Example.com ", " ", LocalDate.of(2026, 12, 12)));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("asha@example.com");
        assertThat(saved.getValue().getName()).isEqualTo("Asha Rao");
        assertThat(saved.getValue().getRole()).isNull();
        assertThat(created.currentDay()).isEqualTo(1); // signup "today" in IST is accepted
        assertThat(created.status()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void duplicateEmailIsAConflict() {
        when(users.existsByEmailIgnoreCase("asha@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateUserRequest(
                "Asha", "asha@example.com", null, LocalDate.of(2026, 12, 10))))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Email already exists");
        verify(users, never()).save(any());
    }

    @Test
    void futureSignupDateIsRejected() {
        assertThatThrownBy(() -> service.create(new CreateUserRequest(
                "Asha", "asha@example.com", null, LocalDate.of(2026, 12, 13))))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void pauseAndResume() {
        User u = new User("Asha", "asha@example.com", null, LocalDate.of(2026, 12, 10));
        when(users.findById(1L)).thenReturn(Optional.of(u));

        assertThat(service.updateStatus(1L, UserStatus.PAUSED).status()).isEqualTo(UserStatus.PAUSED);
        assertThat(service.updateStatus(1L, UserStatus.ACTIVE).status()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void completedCannotBeSetByHand() {
        assertThatThrownBy(() -> service.updateStatus(1L, UserStatus.COMPLETED))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void missingUserIsNotFound() {
        when(users.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(99L)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.delete(99L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteRemovesLogsThenUser() {
        User u = new User("Asha", "asha@example.com", null, LocalDate.of(2026, 12, 10));
        when(users.findById(1L)).thenReturn(Optional.of(u));

        service.delete(1L);

        verify(logs).deleteByUserId(1L);
        verify(users).delete(u);
    }

    @Test
    void listFiltersByStatus() {
        User u = new User("Asha", "asha@example.com", null, LocalDate.of(2026, 12, 10));
        when(users.findByStatusOrderByIdDesc(UserStatus.ACTIVE)).thenReturn(List.of(u));
        when(users.findAllByOrderByIdDesc()).thenReturn(List.of(u, u));

        assertThat(service.list(UserStatus.ACTIVE)).hasSize(1).first()
                .extracting(UserResponse::currentDay).isEqualTo(3L);
        assertThat(service.list(null)).hasSize(2);
    }
}
