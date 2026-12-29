package com.stackup.assessment_service.mcq.service;

import com.stackup.assessment_service.mcq.repository.McqMediaRefRepository;
import com.stackup.assessment_service.media.service.MediaUsageGuard;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class McqMediaUsageGuard implements MediaUsageGuard {

    private final McqMediaRefRepository mcqMediaRefRepository;

    public McqMediaUsageGuard(McqMediaRefRepository mcqMediaRefRepository) {
        this.mcqMediaRefRepository = mcqMediaRefRepository;
    }

    @Override
    public boolean isFileInUse(UUID fileId) {
        return mcqMediaRefRepository.existsByIdFileId(fileId);
    }
}
