package com.stackup.assessment_service.assessment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "assessment_option_snapshots")
@Getter
@Setter
@NoArgsConstructor
public class AssessmentOptionSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_snapshot_id", nullable = false)
    private AssessmentQuestionSnapshot questionSnapshot;

    @Column(name = "source_option_id")
    private UUID sourceOptionId;

    @Column(name = "option_order", nullable = false)
    private int optionOrder;

    @Column(name = "label_markdown", nullable = false, columnDefinition = "TEXT")
    private String labelMarkdown;

    @Column(name = "is_correct", nullable = false)
    private boolean correct = false;
}
