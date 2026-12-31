package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface AssessmentRepository extends JpaRepository<Assessment, UUID>, AssessmentRepositoryCustom {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Assessment a where a.id = :id")
    Optional<Assessment> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select a from Assessment a where a.id = :id")
    Optional<Assessment> findByIdForShare(@Param("id") UUID id);

    boolean existsByIdAndStatus(UUID id, AssessmentStatus status);

    boolean existsByIdAndStoppedAtIsNotNull(UUID id);
}
