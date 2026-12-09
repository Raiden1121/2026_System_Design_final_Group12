package edu.ncu.systemdesign.auth;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.time.Instant;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Integer> {
    Optional<Member> findByEmail(String email);
    Optional<Member> findByStudentId(String studentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Member u where u.id = :id")
    Optional<Member> findLockedById(@Param("id") Integer id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Member> findByVerificationTokenAndVerifiedFalse(String token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Member> findByResetPasswordTokenAndResetPasswordExpiresAfter(String token, Instant now);
}
