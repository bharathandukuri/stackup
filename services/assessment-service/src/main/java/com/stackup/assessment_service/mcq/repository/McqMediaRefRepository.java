package com.stackup.assessment_service.mcq.repository;

import com.stackup.assessment_service.mcq.model.McqMediaRef;
import com.stackup.assessment_service.mcq.model.McqMediaRefId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface McqMediaRefRepository extends JpaRepository<McqMediaRef, McqMediaRefId>, McqMediaRefRepositoryCustom {

    boolean existsByIdFileId(UUID fileId);

    List<McqMediaRef> findAllByIdMcqId(UUID mcqId);
}
