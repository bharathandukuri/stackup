package com.stackup.assessment_service.mcq.model;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "mcq_media_refs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class McqMediaRef {

    @EmbeddedId
    private McqMediaRefId id;
}
