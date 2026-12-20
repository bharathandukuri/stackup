package com.stackup.assessment_service;

import com.stackup.assessment_service.testsupport.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class AssessmentServiceApplicationTests {

    @Test
    void contextLoads() {
    }
}
