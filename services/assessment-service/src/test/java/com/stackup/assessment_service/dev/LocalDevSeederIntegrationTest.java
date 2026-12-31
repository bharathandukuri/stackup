package com.stackup.assessment_service.dev;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentWindowState;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionMediaRefRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.attempt.model.Attempt;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import com.stackup.assessment_service.attempt.repository.InvitationEmailOutboxRepository;
import com.stackup.assessment_service.attempt.service.AttemptScoringService;
import com.stackup.assessment_service.mcq.repository.McqMediaRefRepository;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import com.stackup.assessment_service.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalDevSeederIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private McqRepository mcqRepository;

    @Autowired
    private McqMediaRefRepository mcqMediaRefRepository;

    @Autowired
    private MediaStorageService mediaStorageService;

    @Autowired
    private AssessmentRepository assessmentRepository;

    @Autowired
    private AssessmentQuestionRepository assessmentQuestionRepository;

    @Autowired
    private AssessmentQuestionSnapshotRepository snapshotRepository;

    @Autowired
    private AssessmentQuestionMediaRefRepository snapshotMediaRefRepository;

    @Autowired
    private AssessmentInvitationRepository invitationRepository;

    @Autowired
    private InvitationEmailOutboxRepository outboxRepository;

    @Autowired
    private AttemptRepository attemptRepository;

    @Autowired
    private AttemptAnswerRepository attemptAnswerRepository;

    @Autowired
    private AttemptScoringService scoringService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private LocalDevSeeder newSeeder(MockEnvironment env, int loadCandidates, String dbUrl) {
        return new LocalDevSeeder(
                env,
                userRepository,
                passwordEncoder,
                topicRepository,
                mcqRepository,
                mcqMediaRefRepository,
                mediaStorageService,
                assessmentRepository,
                assessmentQuestionRepository,
                snapshotRepository,
                snapshotMediaRefRepository,
                invitationRepository,
                attemptRepository,
                attemptAnswerRepository,
                scoringService,
                transactionTemplate,
                loadCandidates,
                dbUrl,
                false);
    }

    @Test
    void refusesToRunInProductionProfileOrNonLocalDatabase() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("spring.profiles.active", "prod");
        prodEnv.setActiveProfiles("prod");
        LocalDevSeeder prodSeeder = newSeeder(prodEnv, 0, "jdbc:postgresql://localhost:5432/stackup");
        assertThatThrownBy(() -> prodSeeder.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod");

        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        LocalDevSeeder remoteDbSeeder = newSeeder(devEnv, 0, "jdbc:postgresql://prod-db.internal:5432/stackup");
        assertThatThrownBy(() -> remoteDbSeeder.run(new DefaultApplicationArguments()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("non-local");
    }

    @Test
    void seedsIdempotentlyWithSevenMinuteAssessmentImageQuestionLoadOptionAndZeroOutboxEmails() {
        MockEnvironment devEnv = new MockEnvironment();
        devEnv.setActiveProfiles("dev");
        LocalDevSeeder seeder = newSeeder(devEnv, 5, "jdbc:postgresql://localhost:5432/stackup");

        seeder.run(new DefaultApplicationArguments());

        long usersAfterFirst = userRepository.count();
        long assessmentsAfterFirst = assessmentRepository.count();
        long attemptsAfterFirst = attemptRepository.count();
        assertThat(usersAfterFirst).isEqualTo(9); // 1 admin + 3 core + 5 load
        assertThat(assessmentsAfterFirst).isEqualTo(5);
        assertThat(outboxRepository.count()).isZero(); // Never queues real emails
        assertThat(mcqMediaRefRepository.count()).isEqualTo(1);
        assertThat(snapshotMediaRefRepository.count()).isGreaterThanOrEqualTo(1);

        Assessment quickSprint = assessmentRepository.findAll().stream()
                .filter(a -> a.getTitle().equals("Quick 7-Minute Aptitude Sprint"))
                .findFirst()
                .orElseThrow();
        assertThat(quickSprint.getDurationMinutes()).isEqualTo(7);
        assertThat(AssessmentWindowState.compute(quickSprint.getStartsAt(), quickSprint.getEndsAt(), Instant.now()))
                .isEqualTo(AssessmentWindowState.LIVE);

        User cand1 = userRepository.findByEmailIgnoreCase("candidate1@stackup.local").orElseThrow();
        Assessment completed = assessmentRepository.findAll().stream()
                .filter(a -> a.getTitle().equals("Completed Aptitude Evaluation"))
                .findFirst()
                .orElseThrow();
        Attempt completedAttempt = attemptRepository
                .findActiveByAssessmentIdAndUserId(completed.getId(), cand1.getId())
                .orElseThrow();
        assertThat(completedAttempt.getStatus()).isEqualTo(AttemptStatus.SUBMITTED);
        assertThat(completedAttempt.getScore()).isEqualByComparingTo("1.50");
        assertThat(completedAttempt.getMaxScore()).isEqualByComparingTo("7.00");

        // Re-run refreshes dates and stays idempotent
        seeder.run(new DefaultApplicationArguments());
        assertThat(userRepository.count()).isEqualTo(usersAfterFirst);
        assertThat(assessmentRepository.count()).isEqualTo(assessmentsAfterFirst);
        assertThat(attemptRepository.count()).isEqualTo(attemptsAfterFirst);
        assertThat(outboxRepository.count()).isZero();
    }
}
