package com.stackup.assessment_service.common.token.model;

import java.time.Instant;
import java.util.UUID;

/**
 * JSON payload stored in Redis for a hashed single-use action token.
 */
public record ActionTokenPayload(
        UUID userId,
        TokenPurpose purpose,
        String email,
        Instant issuedAt
) {
}
