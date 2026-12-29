package com.stackup.assessment_service.mcq.model;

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
public class McqMediaRefId implements Serializable {

    @Column(name = "mcq_id", nullable = false)
    private UUID mcqId;

    @Column(name = "file_id", nullable = false)
    private UUID fileId;
}
