package com.stackup.assessment_service.attempt.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "assessment_stop_markers")
@Getter
@Setter
@NoArgsConstructor
public class AssessmentStopMarker {

    @Id
    @Column(name = "assessment_id", nullable = false)
    private UUID assessmentId;

    @Column(name = "stopping_at", nullable = false)
    private Instant stoppingAt;

    @Column(name = "stopped_by")
    private UUID stoppedBy;
}
