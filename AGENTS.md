# Agent Instructions

## Git Workflow
- **Never commit to `main`.** Always create or switch to a feature/fix branch before making changes, and let the user commit unless explicitly instructed otherwise.

## Backend Architecture (`services/assessment-service`)

### Repository & Query Boundaries
- **All query logic belongs in the repository layer.** Services must never inject or use `EntityManager`, `JdbcTemplate`, `NamedParameterJdbcTemplate`, native SQL, JPQL, Criteria API, or `Specification` composition directly.
- **Simple queries**: Use Spring Data derived query methods or `@Query` annotations on the repository interface.
- **Dynamic or complex queries**: Put them in a Spring Data custom repository fragment (`<Entity>RepositoryCustom` + `<Entity>RepositoryCustomImpl`), extended by `<Entity>Repository`.
- **Service responsibilities**: Services keep business rules, validation, and `@Transactional` boundaries; they pass filter/query objects to repositories and receive domain/projection results.
- **Projections & N+1 prevention**: Fetch only the columns needed for list/summary views (projections) and avoid N+1 queries.
- **Tests**: Add integration tests for every custom repository query method.
