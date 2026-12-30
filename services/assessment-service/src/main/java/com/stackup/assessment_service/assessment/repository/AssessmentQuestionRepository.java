package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.assessment.model.AssessmentQuestion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AssessmentQuestionRepository extends JpaRepository<AssessmentQuestion, UUID> {

    boolean existsByMcqId(UUID mcqId);

    boolean existsByMcqIdIn(Collection<UUID> mcqIds);

    List<AssessmentQuestion> findAllByAssessmentIdOrderByQuestionOrderAsc(UUID assessmentId);
}
