package com.stackup.assessment_service.assessment.model;

import java.time.Instant;

public enum AssessmentWindowState {
    UNSCHEDULED,
    UPCOMING,
    LIVE,
    ENDED;

    public static AssessmentWindowState compute(Instant startsAt, Instant endsAt, Instant now) {
        if (startsAt == null || endsAt == null) {
            return UNSCHEDULED;
        }
        if (now.isBefore(startsAt)) {
            return UPCOMING;
        }
        if (now.isBefore(endsAt)) {
            return LIVE;
        }
        return ENDED;
    }
}
