package com.stackup.assessment_service.user.repository;

import com.stackup.assessment_service.user.dto.UserStatsResponse;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmailIgnoreCase(String email);

    @Query("SELECT u FROM User u WHERE LOWER(u.email) IN :emails")
    List<User> findByLowerEmailIn(@Param("emails") Collection<String> emails);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByRole(Role role);

    List<User> findAllByOrderByCreatedAtDesc();

    @Query("""
            SELECT LOWER(u.email) AS email, u.role AS role
            FROM User u
            WHERE LOWER(u.email) IN :emails
            """)
    List<UserEmailRoleProjection> findEmailAndRoleByLowerEmailIn(@Param("emails") Collection<String> emails);

    interface UserEmailRoleProjection {
        String getEmail();

        Role getRole();
    }

    @Query("""
            SELECT new com.stackup.assessment_service.user.dto.UserStatsResponse(
                COUNT(u),
                COALESCE(SUM(CASE WHEN u.enabled = true THEN 1L ELSE 0L END), 0L),
                COALESCE(SUM(CASE WHEN u.enabled = false THEN 1L ELSE 0L END), 0L),
                COALESCE(SUM(CASE WHEN u.emailVerified = true THEN 1L ELSE 0L END), 0L),
                COALESCE(SUM(CASE WHEN u.emailVerified = false THEN 1L ELSE 0L END), 0L),
                COALESCE(SUM(CASE WHEN u.role = com.stackup.assessment_service.user.model.Role.ADMIN THEN 1L ELSE 0L END), 0L),
                COALESCE(SUM(CASE WHEN u.role = com.stackup.assessment_service.user.model.Role.CREATOR THEN 1L ELSE 0L END), 0L),
                COALESCE(SUM(CASE WHEN u.role = com.stackup.assessment_service.user.model.Role.CANDIDATE THEN 1L ELSE 0L END), 0L)
            )
            FROM User u
            """)
    UserStatsResponse fetchUserStats();
}
