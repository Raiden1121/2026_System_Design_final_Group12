package edu.ncu.systemdesign.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import java.time.Instant;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Integer> {
    Optional<User> findByEmail(String email);
    Optional<User> findByStudentId(String studentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findByVerificationTokenAndVerifiedFalse(String token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<User> findByResetPasswordTokenAndResetPasswordExpiresAfter(String token, Instant now);
}
