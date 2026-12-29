package com.stackup.assessment_service.media.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MediaCleanupScheduler {

    private final MediaCleanupService mediaCleanupService;

    public MediaCleanupScheduler(MediaCleanupService mediaCleanupService) {
        this.mediaCleanupService = mediaCleanupService;
    }

    @Scheduled(cron = "${app.media.cleanup-cron}")
    public void runCleanup() {
        mediaCleanupService.cleanupOrphans();
    }
}
