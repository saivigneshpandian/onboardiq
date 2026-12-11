package com.onboardiq.repository;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import com.onboardiq.domain.User;
import com.onboardiq.domain.UserStatus;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByEmailIgnoreCase(String email);

    List<User> findAllByOrderByIdDesc();

    List<User> findByStatusOrderByIdDesc(UserStatus status);

    long countByStatus(UserStatus status);

    long countByStatusAndSignupDate(UserStatus status, LocalDate signupDate);

    @Modifying
    @Transactional
    @Query("update User u set u.status = :status where u.id = :id")
    int updateStatus(@Param("id") Long id, @Param("status") UserStatus status);

    /**
     * Marks ACTIVE users whose sequence is over (signed up before {@code cutoff}) as COMPLETED,
     * so users added after their last day stop showing as active.
     */
    @Modifying
    @Transactional
    @Query("update User u set u.status = com.onboardiq.domain.UserStatus.COMPLETED "
            + "where u.status = com.onboardiq.domain.UserStatus.ACTIVE and u.signupDate < :cutoff")
    int completeUsersSignedUpBefore(@Param("cutoff") LocalDate cutoff);
}
