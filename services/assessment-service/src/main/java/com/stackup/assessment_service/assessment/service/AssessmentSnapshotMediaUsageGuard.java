package com.stackup.assessment_service.assessment.service;

import com.stackup.assessment_service.assessment.repository.AssessmentQuestionMediaRefRepository;
import com.stackup.assessment_service.media.service.MediaUsageGuard;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class AssessmentSnapshotMediaUsageGuard implements MediaUsageGuard {

    private final AssessmentQuestionMediaRefRepository mediaRefRepository;

    public AssessmentSnapshotMediaUsageGuard(AssessmentQuestionMediaRefRepository mediaRefRepository) {
        this.mediaRefRepository = mediaRefRepository;
    }

    @Override
    public boolean isFileInUse(UUID fileId) {
        return mediaRefRepository.existsByIdFileId(fileId);
    }
}
