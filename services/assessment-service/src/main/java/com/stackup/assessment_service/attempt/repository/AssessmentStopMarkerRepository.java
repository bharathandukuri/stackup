package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.AssessmentStopMarker;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AssessmentStopMarkerRepository extends JpaRepository<AssessmentStopMarker, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO assessment_stop_markers (assessment_id, stopping_at, stopped_by)
            SELECT id, :stoppingAt, :stoppedBy
            FROM assessments
            WHERE id = :assessmentId
              AND status = 'PUBLISHED'
            ON CONFLICT (assessment_id) DO NOTHING
            """, nativeQuery = true)
    int markStoppingIfPublished(
            @Param("assessmentId") UUID assessmentId,
            @Param("stoppingAt") Instant stoppingAt,
            @Param("stoppedBy") UUID stoppedBy);

    @Query(value = """
            SELECT m.assessment_id
            FROM assessment_stop_markers m
            JOIN assessments a ON a.id = m.assessment_id
            WHERE a.stopped_at IS NULL
              AND a.status = 'PUBLISHED'
            ORDER BY m.stopping_at ASC, m.assessment_id ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<UUID> findPendingStopAssessmentIds(@Param("limit") int limit);
}
