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

    int countByAssessmentId(UUID assessmentId);

    @Query("""
            select count(s) > 0
            from AssessmentQuestionSnapshot s
            join Assessment a on a.id = s.assessmentId
            where s.sourceMcqId = :sourceMcqId
              and a.status = 'PUBLISHED'
            """)
    boolean existsPublishedBySourceMcqId(@Param("sourceMcqId") UUID sourceMcqId);

    @Query("""
            select distinct s
            from AssessmentQuestionSnapshot s
            left join fetch s.options
            where s.assessmentId = :assessmentId
            order by s.questionOrder asc
            """)
    List<AssessmentQuestionSnapshot> findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(
            @Param("assessmentId") UUID assessmentId);

    @Query("""
            select distinct s
            from AssessmentQuestionSnapshot s
            left join fetch s.options
            where s.id = :id
              and s.assessmentId = :assessmentId
            """)
    java.util.Optional<AssessmentQuestionSnapshot> findWithOptionsByIdAndAssessmentId(
            @Param("id") UUID id,
            @Param("assessmentId") UUID assessmentId);

    @Modifying(flushAutomatically = true)
    @Query("delete from AssessmentQuestionSnapshot s where s.assessmentId = :assessmentId")
    void deleteByAssessmentId(@Param("assessmentId") UUID assessmentId);
}
