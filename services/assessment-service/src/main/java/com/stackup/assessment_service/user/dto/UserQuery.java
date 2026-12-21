package com.stackup.assessment_service.user.dto;

import com.stackup.assessment_service.user.model.Role;

import java.util.List;

public record UserQuery(
        int page,
        int size,
        String search,
        List<Role> roles,
        Boolean enabled,
        Boolean emailVerified,
        String sortBy,
        String sortDir
) {
    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 10;
    public static final int MAX_SIZE = 100;

    public int normalizedPage() {
        return Math.max(page, 0);
    }

    public int normalizedSize() {
        if (size <= 0) {
            return DEFAULT_SIZE;
        }
        return Math.min(size, MAX_SIZE);
    }
}
