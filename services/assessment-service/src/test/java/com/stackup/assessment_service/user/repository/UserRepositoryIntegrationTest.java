package com.stackup.assessment_service.user.repository;

import com.stackup.assessment_service.config.PostgresConfig;
import com.stackup.assessment_service.testsupport.TestcontainersConfiguration;
import com.stackup.assessment_service.user.dto.UserStatsResponse;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, PostgresConfig.class})
@ActiveProfiles("test")
class UserRepositoryIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanUsers() {
        userRepository.deleteAll();
        userRepository.flush();
    }

    @Test
    void persistsNormalizedFieldsAuditedTimestampsAndCaseInsensitiveQueries() {
        User user = new User();
        user.setEmail("  Ada@Example.COM ");
        user.setPasswordHash("hashed");
        user.setFullName("  Ada Lovelace  ");
        user.setRole(Role.CANDIDATE);
        user.setEnabled(true);

        User saved = userRepository.saveAndFlush(user);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getEmail()).isEqualTo("ada@example.com");
        assertThat(saved.getFullName()).isEqualTo("Ada Lovelace");
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();

        assertThat(userRepository.existsByEmailIgnoreCase("ADA@example.com")).isTrue();
        assertThat(userRepository.findByEmailIgnoreCase("ADA@example.com"))
                .isPresent()
                .get()
                .extracting(User::getId)
                .isEqualTo(saved.getId());
    }

    @Test
    void findAllByOrderByCreatedAtDescReturnsNewestFirst() throws Exception {
        User older = saveUser("older@example.com", "Older User", Role.CANDIDATE);
        Thread.sleep(15);
        User newer = saveUser("newer@example.com", "Newer User", Role.ADMIN);

        List<User> users = userRepository.findAllByOrderByCreatedAtDesc();

        assertThat(users).extracting(User::getId).containsExactly(newer.getId(), older.getId());
    }

    @Test
    void databaseEnforcesCaseInsensitiveEmailUniquenessConstraint() {
        saveUser("unique@example.com", "First", Role.CANDIDATE);

        assertThatThrownBy(() -> {
            jdbcTemplate.update(
                    "INSERT INTO users (id, email, password_hash, full_name, role, enabled) VALUES (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(),
                    "UNIQUE@Example.com",
                    "hash",
                    "Second",
                    "CANDIDATE",
                    true);
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseEnforcesValidRoleCheckConstraint() {
        assertThatThrownBy(() -> {
            jdbcTemplate.update(
                    "INSERT INTO users (id, email, password_hash, full_name, role, enabled) VALUES (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(),
                    "rolecheck@example.com",
                    "hash",
                    "Invalid Role",
                    "SUPERUSER",
                    true);
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void specificationsFilterAndFetchUserStatsWorkAgainstPostgres() {
        UserStatsResponse emptyStats = userRepository.fetchUserStats();
        assertThat(emptyStats.total()).isZero();
        assertThat(emptyStats.active()).isZero();

        User admin = saveUserWithFlags("admin@example.com", "Platform Admin", Role.ADMIN, true, true);
        saveUserWithFlags("alice_100%@example.com", "Alice Creator", Role.CREATOR, true, false);
        saveUserWithFlags("bob@example.com", "Bob Candidate", Role.CANDIDATE, false, true);

        UserStatsResponse stats = userRepository.fetchUserStats();
        assertThat(stats.total()).isEqualTo(3);
        assertThat(stats.active()).isEqualTo(2);
        assertThat(stats.disabled()).isEqualTo(1);
        assertThat(stats.verified()).isEqualTo(2);
        assertThat(stats.pending()).isEqualTo(1);
        assertThat(stats.admins()).isEqualTo(1);
        assertThat(stats.creators()).isEqualTo(1);
        assertThat(stats.candidates()).isEqualTo(1);

        // Escaped '%' and '_' in LIKE search should match only the literal email
        Page<User> escaped = userRepository.findAll(
                UserSpecifications.withFilters("100%", null, null, null),
                PageRequest.of(0, 10));
        assertThat(escaped.getContent())
                .extracting(User::getEmail)
                .containsExactly("alice_100%@example.com");

        Page<User> filtered = userRepository.findAll(
                UserSpecifications.withFilters(
                        null,
                        List.of(Role.ADMIN, Role.CREATOR),
                        true,
                        true),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "fullName")));
        assertThat(filtered.getContent())
                .extracting(User::getId)
                .containsExactly(admin.getId());
    }

    private User saveUser(String email, String fullName, Role role) {
        return saveUserWithFlags(email, fullName, role, true, false);
    }

    private User saveUserWithFlags(
            String email,
            String fullName,
            Role role,
            boolean enabled,
            boolean emailVerified) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hash");
        user.setFullName(fullName);
        user.setRole(role);
        user.setEnabled(enabled);
        user.setEmailVerified(emailVerified);
        return userRepository.saveAndFlush(user);
    }
}
