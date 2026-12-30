package com.stackup.assessment_service.assessment.model;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "assessment_question_media_refs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class AssessmentQuestionMediaRef {

    @EmbeddedId
    private AssessmentQuestionMediaRefId id;
}
