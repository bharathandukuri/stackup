package com.stackup.assessment_service.assessment.repository;

import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AssessmentQuestionSnapshotRepository extends JpaRepository<AssessmentQuestionSnapshot, UUID> {

    boolean existsBySourceMcqId(UUID sourceMcqId);

    boolean existsBySourceMcqIdIn(Collection<UUID> sourceMcqIds);

    @Query("""
            select distinct s
            from AssessmentQuestionSnapshot s
            left join fetch s.options
            where s.assessmentId = :assessmentId
            order by s.questionOrder asc
            """)
    List<AssessmentQuestionSnapshot> findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(
            @Param("assessmentId") UUID assessmentId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AssessmentQuestionSnapshot s where s.assessmentId = :assessmentId")
    void deleteByAssessmentId(@Param("assessmentId") UUID assessmentId);
}
