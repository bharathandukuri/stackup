package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRef;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRefId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Set;
import java.util.UUID;

public interface AssessmentQuestionMediaRefRepository
        extends JpaRepository<AssessmentQuestionMediaRef, AssessmentQuestionMediaRefId> {

    boolean existsByIdFileId(UUID fileId);

    @Query("""
            select distinct r.id.fileId
            from AssessmentQuestionMediaRef r
            join AssessmentQuestionSnapshot s on s.id = r.id.questionSnapshotId
            where s.assessmentId = :assessmentId
            """)
    Set<UUID> findFileIdsByAssessmentId(@Param("assessmentId") UUID assessmentId);
}
