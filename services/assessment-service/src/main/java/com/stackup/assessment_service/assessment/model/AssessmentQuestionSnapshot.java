package com.stackup.assessment_service.assessment.model;

import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "assessment_question_snapshots")
@Getter
@Setter
@NoArgsConstructor
public class AssessmentQuestionSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "assessment_id", nullable = false)
    private UUID assessmentId;

    @Column(name = "source_mcq_id", nullable = false)
    private UUID sourceMcqId;

    @Column(name = "question_order", nullable = false)
    private int questionOrder;

    @Column(nullable = false, precision = 8, scale = 2)
    private BigDecimal marks = BigDecimal.ONE;

    @Column(name = "negative_marks", nullable = false, precision = 8, scale = 2)
    private BigDecimal negativeMarks = BigDecimal.ZERO;

    @Column(name = "prompt_markdown", nullable = false, columnDefinition = "TEXT")
    private String promptMarkdown;

    @Column(name = "explanation_markdown", columnDefinition = "TEXT")
    private String explanationMarkdown;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private McqDifficulty difficulty;

    @Enumerated(EnumType.STRING)
    @Column(name = "selection_mode", nullable = false, length = 20)
    private McqSelectionMode selectionMode;

    @OneToMany(mappedBy = "questionSnapshot", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("optionOrder ASC")
    private List<AssessmentOptionSnapshot> options = new ArrayList<>();

    public void replaceOptions(List<AssessmentOptionSnapshot> replacementOptions) {
        this.options.clear();
        for (AssessmentOptionSnapshot option : replacementOptions) {
            option.setQuestionSnapshot(this);
            this.options.add(option);
        }
    }
}
