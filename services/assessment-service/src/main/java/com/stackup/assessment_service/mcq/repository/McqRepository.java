package com.stackup.assessment_service.mcq.repository;

import com.stackup.assessment_service.mcq.model.Mcq;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface McqRepository extends JpaRepository<Mcq, UUID>, McqRepositoryCustom {

    boolean existsByTopicId(UUID topicId);
}
