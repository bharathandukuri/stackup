package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.Attempt;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AttemptRepository extends JpaRepository<Attempt, UUID>, AttemptRepositoryCustom {

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select a from Attempt a where a.id = :id")
    Optional<Attempt> findByIdForShare(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Attempt a where a.id = :id")
    Optional<Attempt> findByIdForUpdate(@Param("id") UUID id);

    @Query("select a.assessmentId from Attempt a where a.id = :id")
    Optional<UUID> findAssessmentIdById(@Param("id") UUID id);

    @Query("""
            select a from Attempt a
            where a.assessmentId = :assessmentId
              and a.userId = :userId
              and a.status <> com.stackup.assessment_service.attempt.model.AttemptStatus.RESET
            """)
    Optional<Attempt> findActiveByAssessmentIdAndUserId(
            @Param("assessmentId") UUID assessmentId,
            @Param("userId") UUID userId);

    @Query("""
            select a from Attempt a
            where a.userId = :userId
              and a.assessmentId in :assessmentIds
              and a.status <> com.stackup.assessment_service.attempt.model.AttemptStatus.RESET
            """)
    List<Attempt> findActiveByUserIdAndAssessmentIdIn(
            @Param("userId") UUID userId,
            @Param("assessmentIds") Collection<UUID> assessmentIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from Attempt a
            where a.assessmentId = :assessmentId
              and a.userId = :userId
              and a.status <> com.stackup.assessment_service.attempt.model.AttemptStatus.RESET
            """)
    Optional<Attempt> findActiveByAssessmentIdAndUserIdForUpdate(
            @Param("assessmentId") UUID assessmentId,
            @Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from Attempt a
            where a.assessmentId = :assessmentId
              and a.status = com.stackup.assessment_service.attempt.model.AttemptStatus.IN_PROGRESS
            order by a.id asc
            """)
    List<Attempt> findAllInProgressByAssessmentIdForUpdate(@Param("assessmentId") UUID assessmentId);

    boolean existsByAssessmentId(UUID assessmentId);

    @Query("""
            select case when count(a) > 0 then true else false end
            from Attempt a
            where a.assessmentId = :assessmentId
              and lower(a.candidateEmail) = :email
              and a.status <> com.stackup.assessment_service.attempt.model.AttemptStatus.RESET
            """)
    boolean existsNonResetByAssessmentIdAndLowerEmail(
            @Param("assessmentId") UUID assessmentId,
            @Param("email") String email);

    @Query("""
            select coalesce(max(a.attemptNumber), 0) + 1
            from Attempt a
            where a.assessmentId = :assessmentId
              and a.userId = :userId
            """)
    int nextAttemptNumber(
            @Param("assessmentId") UUID assessmentId,
            @Param("userId") UUID userId);
}
