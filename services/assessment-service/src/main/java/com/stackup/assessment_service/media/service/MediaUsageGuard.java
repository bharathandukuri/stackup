package com.stackup.assessment_service.media.service;

import java.util.UUID;

public interface MediaUsageGuard {

    boolean isFileInUse(UUID fileId);
}
