package com.stackup.assessment_service.user.model;

public enum Role {
    CANDIDATE,
    CREATOR,
    ADMIN;

    public String asAuthority() {
        return "ROLE_" + name();
    }
}
