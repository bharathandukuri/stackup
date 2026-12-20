package com.stackup.assessment_service.user.repository;

import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class UserSpecifications {

    private static final char LIKE_ESCAPE_CHAR = '\\';

    private UserSpecifications() {
    }

    public static Specification<User> withFilters(
            String search,
            List<Role> roles,
            Boolean enabled,
            Boolean emailVerified) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (search != null && !search.isBlank()) {
                String pattern = "%" + escapeLike(search.trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("email")), pattern, LIKE_ESCAPE_CHAR),
                        cb.like(cb.lower(root.get("fullName")), pattern, LIKE_ESCAPE_CHAR)));
            }

            if (roles != null && !roles.isEmpty()) {
                predicates.add(root.get("role").in(roles));
            }

            if (enabled != null) {
                predicates.add(cb.equal(root.get("enabled"), enabled));
            }

            if (emailVerified != null) {
                predicates.add(cb.equal(root.get("emailVerified"), emailVerified));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLike(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
