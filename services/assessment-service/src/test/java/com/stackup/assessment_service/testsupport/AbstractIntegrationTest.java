package com.stackup.assessment_service.testsupport;

import com.stackup.assessment_service.media.config.MediaProperties;
import com.stackup.assessment_service.topic.repository.TopicRepository;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;
import java.util.stream.Stream;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected TopicRepository topicRepository;

    @Autowired
    protected MediaProperties mediaProperties;

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @Autowired
    protected StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    @AfterEach
    void resetPersistenceState() throws IOException {
        jdbcTemplate.execute("DELETE FROM attempt_answers");
        jdbcTemplate.execute("DELETE FROM attempts");
        jdbcTemplate.execute("DELETE FROM invitation_email_outbox");
        jdbcTemplate.execute("DELETE FROM assessment_invitations");
        jdbcTemplate.execute("DELETE FROM assessment_question_media_refs");
        jdbcTemplate.execute("DELETE FROM assessment_option_snapshots");
        jdbcTemplate.execute("DELETE FROM assessment_question_snapshots");
        jdbcTemplate.execute("DELETE FROM assessment_questions");
        jdbcTemplate.execute("DELETE FROM assessments");
        jdbcTemplate.execute("DELETE FROM mcq_media_refs");
        jdbcTemplate.execute("DELETE FROM mcq_options");
        jdbcTemplate.execute("DELETE FROM mcqs");
        jdbcTemplate.execute("DELETE FROM stored_files");
        jdbcTemplate.execute("DELETE FROM topics WHERE parent_id IS NOT NULL");
        jdbcTemplate.execute("DELETE FROM topics");
        userRepository.deleteAll();
        deleteKeysByPattern("auth:*");
        deleteKeysByPattern("rl:*");
        deleteKeysByPattern("attempt:*");
        clearDirectory(Path.of(mediaProperties.storageDir()));
    }

    private void clearDirectory(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder())
                    .filter(path -> !path.equals(root))
                    .forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ex) {
                            throw new IllegalStateException("Failed to delete test media file: " + path, ex);
                        }
                    });
        }
    }

    private void deleteKeysByPattern(String pattern) {
        Set<String> keys = stringRedisTemplate.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            stringRedisTemplate.delete(keys);
        }
    }
}
