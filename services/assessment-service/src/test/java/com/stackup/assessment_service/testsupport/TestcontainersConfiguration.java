package com.stackup.assessment_service.testsupport;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    private static final PostgreSQLContainer POSTGRES = createPostgresContainer();
    private static final GenericContainer<?> REDIS = createRedisContainer();

    static {
        POSTGRES.start();
        REDIS.start();

        if ("true".equalsIgnoreCase(System.getenv("TESTCONTAINERS_RYUK_DISABLED"))
                && !Boolean.getBoolean("testcontainers.reuse.enable")) {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                REDIS.close();
                POSTGRES.close();
            }, "testcontainers-cleanup"));
        }
    }

    @SuppressWarnings("resource") // Lifecycle managed via singleton reuse and JVM shutdown hook.
    private static PostgreSQLContainer createPostgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:19-alpine"))
                .withDatabaseName("stackup")
                .withUsername("test")
                .withPassword("test")
                .withReuse(true);
    }

    @SuppressWarnings("resource") // Lifecycle managed via singleton reuse and JVM shutdown hook.
    private static GenericContainer<?> createRedisContainer() {
        return new GenericContainer<>(DockerImageName.parse("redis:8.12.1-alpine"))
                .withExposedPorts(6379)
                .withReuse(true);
    }

    @Bean(destroyMethod = "")
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return POSTGRES;
    }

    @Bean(destroyMethod = "")
    @ServiceConnection(name = "redis")
    GenericContainer<?> redisContainer() {
        return REDIS;
    }
}
