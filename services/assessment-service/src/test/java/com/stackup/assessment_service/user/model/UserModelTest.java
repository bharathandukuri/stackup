package com.stackup.assessment_service.user.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserModelTest {

    @Test
    void roleAsAuthorityPrefixesRoleName() {
        assertThat(Role.CANDIDATE.asAuthority()).isEqualTo("ROLE_CANDIDATE");
        assertThat(Role.CREATOR.asAuthority()).isEqualTo("ROLE_CREATOR");
        assertThat(Role.ADMIN.asAuthority()).isEqualTo("ROLE_ADMIN");
    }

    @Test
    void normalizeFieldsTrimsAndLowercasesEmailAndTrimsFullName() {
        User user = new User();
        user.setEmail("  Mixed.Case@Example.COM  ");
        user.setFullName("  Ada Lovelace  ");

        user.normalizeFields();

        assertThat(user.getEmail()).isEqualTo("mixed.case@example.com");
        assertThat(user.getFullName()).isEqualTo("Ada Lovelace");
    }
}
