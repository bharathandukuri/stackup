package com.stackup.assessment_service.mcq.model;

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
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "mcqs")
@Getter
@Setter
@NoArgsConstructor
public class Mcq {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "topic_id", nullable = false)
    private UUID topicId;

    @Column(name = "prompt_markdown", nullable = false, columnDefinition = "TEXT")
    private String promptMarkdown;

    @Column(name = "explanation_markdown", columnDefinition = "TEXT")
    private String explanationMarkdown;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private McqDifficulty difficulty = McqDifficulty.MEDIUM;

    @Enumerated(EnumType.STRING)
    @Column(name = "selection_mode", nullable = false, length = 20)
    private McqSelectionMode selectionMode = McqSelectionMode.SINGLE;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private McqStatus status = McqStatus.DRAFT;

    @Version
    @Column(name = "lock_version", nullable = false)
    private long lockVersion = 0L;

    @Column(name = "created_by")
    private UUID createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "mcq", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("optionOrder ASC")
    private List<McqOption> options = new ArrayList<>();

    public void replaceOptions(List<McqOption> replacementOptions) {
        this.options.clear();
        for (McqOption option : replacementOptions) {
            option.setMcq(this);
            this.options.add(option);
        }
    }
}
