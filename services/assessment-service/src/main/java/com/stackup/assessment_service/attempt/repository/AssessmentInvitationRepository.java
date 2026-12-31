package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.AssessmentInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssessmentInvitationRepository
        extends JpaRepository<AssessmentInvitation, UUID>, AssessmentInvitationRepositoryCustom {

    Optional<AssessmentInvitation> findByIdAndAssessmentId(UUID id, UUID assessmentId);

    long countByAssessmentIdAndRevokedAtIsNull(UUID assessmentId);

    @Query("""
            select case when count(i) > 0 then true else false end
            from AssessmentInvitation i
            where i.assessmentId = :assessmentId
              and lower(i.email) = :email
              and i.revokedAt is null
            """)
    boolean existsActiveByAssessmentIdAndLowerEmail(
            @Param("assessmentId") UUID assessmentId,
            @Param("email") String email);

    @Query("""
            SELECT i
            FROM AssessmentInvitation i
            WHERE i.assessmentId = :assessmentId
              AND LOWER(i.email) IN :emails
            """)
    List<AssessmentInvitation> findByAssessmentIdAndLowerEmailIn(
            @Param("assessmentId") UUID assessmentId,
            @Param("emails") Collection<String> emails);
}
