package com.stackup.assessment_service.attempt.repository;

import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AttemptAnswerRepository
        extends JpaRepository<AttemptAnswer, UUID>, AttemptAnswerRepositoryCustom {

    List<AttemptAnswer> findByAttemptId(UUID attemptId);
}
