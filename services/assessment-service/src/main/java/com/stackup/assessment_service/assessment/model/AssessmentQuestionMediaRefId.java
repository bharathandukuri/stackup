package com.stackup.assessment_service.assessment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.UUID;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class AssessmentQuestionMediaRefId implements Serializable {

    @Column(name = "question_snapshot_id", nullable = false)
    private UUID questionSnapshotId;

    @Column(name = "file_id", nullable = false)
    private UUID fileId;
}
