package com.stackup.assessment_service.dev;

import com.stackup.assessment_service.assessment.model.Assessment;
import com.stackup.assessment_service.assessment.model.AssessmentOptionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentQuestion;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRef;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionMediaRefId;
import com.stackup.assessment_service.assessment.model.AssessmentQuestionSnapshot;
import com.stackup.assessment_service.assessment.model.AssessmentStatus;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionMediaRefRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentQuestionSnapshotRepository;
import com.stackup.assessment_service.assessment.repository.AssessmentRepository;
import com.stackup.assessment_service.attempt.model.AnswerGradingStatus;
import com.stackup.assessment_service.attempt.model.AssessmentInvitation;
import com.stackup.assessment_service.attempt.model.Attempt;
import com.stackup.assessment_service.attempt.model.AttemptAnswer;
import com.stackup.assessment_service.attempt.model.AttemptStatus;
import com.stackup.assessment_service.attempt.model.InvitationDeliveryStatus;
import com.stackup.assessment_service.attempt.model.QuestionType;
import com.stackup.assessment_service.attempt.repository.AssessmentInvitationRepository;
import com.stackup.assessment_service.attempt.repository.AttemptAnswerRepository;
import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import com.stackup.assessment_service.attempt.service.AttemptScoringService;
import com.stackup.assessment_service.attempt.service.AttemptScoringService.AttemptScoreSummary;
import com.stackup.assessment_service.mcq.model.Mcq;
import com.stackup.assessment_service.mcq.model.McqDifficulty;
import com.stackup.assessment_service.mcq.model.McqMediaRef;
import com.stackup.assessment_service.mcq.model.McqMediaRefId;
import com.stackup.assessment_service.mcq.model.McqOption;
import com.stackup.assessment_service.mcq.model.McqSelectionMode;
import com.stackup.assessment_service.mcq.model.McqStatus;
import com.stackup.assessment_service.mcq.repository.McqMediaRefRepository;
import com.stackup.assessment_service.mcq.repository.McqRepository;
import com.stackup.assessment_service.media.service.MediaStorageService;
import com.stackup.assessment_service.media.service.StoredFileInfo;
import com.stackup.assessment_service.topic.model.Topic;
import com.stackup.assessment_service.topic.repository.TopicRepository;
import com.stackup.assessment_service.user.model.Role;
import com.stackup.assessment_service.user.model.User;
import com.stackup.assessment_service.user.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Component
@Profile("dev")
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true")
public class LocalDevSeeder implements ApplicationRunner {

    static final String ADMIN_EMAIL = "admin@stackup.local";
    static final String ADMIN_PASSWORD = "AdminPass123!";
    static final String CANDIDATE_PASSWORD = "CandidatePass123!";

    private final Environment environment;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final TopicRepository topicRepository;
    private final McqRepository mcqRepository;
    private final McqMediaRefRepository mcqMediaRefRepository;
    private final MediaStorageService mediaStorageService;
    private final AssessmentRepository assessmentRepository;
    private final AssessmentQuestionRepository assessmentQuestionRepository;
    private final AssessmentQuestionSnapshotRepository snapshotRepository;
    private final AssessmentQuestionMediaRefRepository snapshotMediaRefRepository;
    private final AssessmentInvitationRepository invitationRepository;
    private final AttemptRepository attemptRepository;
    private final AttemptAnswerRepository attemptAnswerRepository;
    private final AttemptScoringService scoringService;
    private final TransactionTemplate transactionTemplate;
    private final int loadCandidates;
    private final String datasourceUrl;
    private final boolean exitAfterRun;
    @Autowired(required = false)
    private ConfigurableApplicationContext applicationContext;

    public LocalDevSeeder(
            Environment environment,
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            TopicRepository topicRepository,
            McqRepository mcqRepository,
            McqMediaRefRepository mcqMediaRefRepository,
            MediaStorageService mediaStorageService,
            AssessmentRepository assessmentRepository,
            AssessmentQuestionRepository assessmentQuestionRepository,
            AssessmentQuestionSnapshotRepository snapshotRepository,
            AssessmentQuestionMediaRefRepository snapshotMediaRefRepository,
            AssessmentInvitationRepository invitationRepository,
            AttemptRepository attemptRepository,
            AttemptAnswerRepository attemptAnswerRepository,
            AttemptScoringService scoringService,
            TransactionTemplate transactionTemplate,
            @Value("${app.seed.load-candidates:0}") int loadCandidates,
            @Value("${spring.datasource.url:}") String datasourceUrl,
            @Value("${app.seed.exit-after-run:false}") boolean exitAfterRun) {
        this.environment = environment;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.topicRepository = topicRepository;
        this.mcqRepository = mcqRepository;
        this.mcqMediaRefRepository = mcqMediaRefRepository;
        this.mediaStorageService = mediaStorageService;
        this.assessmentRepository = assessmentRepository;
        this.assessmentQuestionRepository = assessmentQuestionRepository;
        this.snapshotRepository = snapshotRepository;
        this.snapshotMediaRefRepository = snapshotMediaRefRepository;
        this.invitationRepository = invitationRepository;
        this.attemptRepository = attemptRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.scoringService = scoringService;
        this.transactionTemplate = transactionTemplate;
        this.loadCandidates = Math.max(0, loadCandidates);
        this.datasourceUrl = datasourceUrl;
        this.exitAfterRun = exitAfterRun;
    }

    @Override
    public void run(ApplicationArguments args) {
        guardAgainstProduction();

        SeedSummary summary = transactionTemplate.execute(status -> seedAll());
        if (summary != null) {
            printSummary(summary);
        }
        if (exitAfterRun && applicationContext != null) {
            int exitCode = SpringApplication.exit(applicationContext, () -> 0);
            System.exit(exitCode);
        }
    }

    private void guardAgainstProduction() {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException("Refusing to run LocalDevSeeder when 'prod' profile is active");
        }
        String url = datasourceUrl == null ? "" : datasourceUrl.toLowerCase(Locale.ROOT);
        if (!url.isBlank()
                && !url.contains("//localhost")
                && !url.contains("//127.0.0.1")
                && !url.contains("//postgres:")
                && !url.contains("//postgres/")) {
            throw new IllegalStateException("Refusing to run LocalDevSeeder against non-local datasource: " + datasourceUrl);
        }
    }

    private SeedSummary seedAll() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        // 1. Users (encode candidate password once for fast 500-user load seeding)
        User admin = ensureUser(ADMIN_EMAIL, "Platform Admin", passwordEncoder.encode(ADMIN_PASSWORD), Role.ADMIN);
        String encodedCandidatePassword = passwordEncoder.encode(CANDIDATE_PASSWORD);
        User cand1 = ensureUser("candidate1@stackup.local", "Candidate One", encodedCandidatePassword, Role.CANDIDATE);
        User cand2 = ensureUser("candidate2@stackup.local", "Candidate Two", encodedCandidatePassword, Role.CANDIDATE);
        User cand3 = ensureUser("candidate3@stackup.local", "Candidate Three", encodedCandidatePassword, Role.CANDIDATE);

        List<User> loadUsers = new ArrayList<>();
        if (loadCandidates > 0) {
            List<String> loadEmails = new ArrayList<>(loadCandidates);
            for (int i = 1; i <= loadCandidates; i++) {
                loadEmails.add(String.format("load-%03d@stackup.local", i));
            }
            java.util.Map<String, User> existingByEmail = userRepository.findByLowerEmailIn(loadEmails)
                    .stream()
                    .collect(java.util.stream.Collectors.toMap(
                            u -> u.getEmail().toLowerCase(Locale.ROOT),
                            java.util.function.Function.identity()));
            List<User> toCreate = new ArrayList<>();
            for (int i = 0; i < loadCandidates; i++) {
                String email = loadEmails.get(i);
                User existing = existingByEmail.get(email);
                if (existing != null) {
                    loadUsers.add(existing);
                } else {
                    User u = new User();
                    u.setEmail(email);
                    u.setFullName("Load Candidate " + (i + 1));
                    u.setPasswordHash(encodedCandidatePassword);
                    u.setRole(Role.CANDIDATE);
                    u.setEmailVerified(true);
                    u.setEnabled(true);
                    toCreate.add(u);
                }
            }
            if (!toCreate.isEmpty()) {
                loadUsers.addAll(userRepository.saveAll(toCreate));
                userRepository.flush();
            }
        }

        // 2. Topics
        Topic aptitude = ensureTopic("Aptitude", "aptitude", null);
        Topic numberSystem = ensureTopic("Number System", "number-system", aptitude.getId());
        Topic profitLoss = ensureTopic("Profit & Loss", "profit-loss", aptitude.getId());
        Topic algorithms = ensureTopic("Algorithms", "algorithms", null);
        Topic graphs = ensureTopic("Graphs", "graphs", algorithms.getId());

        // 3. Sample image stored via MediaStorageService
        StoredFileInfo diagramFile = mediaStorageService.storeImage(
                generateSampleDiagramPng(),
                "seed-graph-diagram.png",
                "image/png",
                admin.getId());

        // 4. MCQs (6 published including 1 with image & KaTeX, plus 1 draft)
        Mcq q1 = ensureMcq(
                numberSystem.getId(),
                "What is the remainder when $2^{10}$ is divided by $7$?",
                "Using Fermat's Little Theorem / modular arithmetic: $2^3 = 8 \\equiv 1 \\pmod{7}$, so $2^{10} = (2^3)^3 \\cdot 2 \\equiv 2 \\pmod{7}$.",
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                null,
                List.of(
                        new OptionSeed("1", false),
                        new OptionSeed("2", true),
                        new OptionSeed("4", false),
                        new OptionSeed("6", false)));

        Mcq q2 = ensureMcq(
                profitLoss.getId(),
                "An item is bought for \\$200 and sold for \\$250. Which statements are true?",
                "Profit is $250 - 200 = 50$, which is $\\frac{50}{200} = 25\\%$ of cost price.",
                McqDifficulty.MEDIUM,
                McqSelectionMode.MULTI,
                McqStatus.PUBLISHED,
                null,
                List.of(
                        new OptionSeed("Profit is \\$50", true),
                        new OptionSeed("Profit percentage is 25%", true),
                        new OptionSeed("Loss is 20%", false),
                        new OptionSeed("Selling price equals cost price", false)));

        Mcq q3 = ensureMcq(
                graphs.getId(),
                "Consider the sample diagram below:\n\n![Seed Graph Diagram](file:" + diagramFile.id() + ")\n\nWhich traversal visits nodes level by level?",
                "Breadth-First Search (BFS) explores all neighbors at the current depth before moving deeper.",
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                diagramFile.id(),
                List.of(
                        new OptionSeed("Breadth-First Search (BFS)", true),
                        new OptionSeed("Depth-First Search (DFS)", false),
                        new OptionSeed("Topological Sort", false),
                        new OptionSeed("Kruskal's Algorithm", false)));

        Mcq q4 = ensureMcq(
                graphs.getId(),
                "What is the worst-case time complexity of Dijkstra's algorithm with a binary heap ($V$ vertices, $E$ edges)?",
                "Each vertex extract-min and edge relaxation takes $O(\\log V)$ time, yielding $O((V + E)\\log V)$.",
                McqDifficulty.HARD,
                McqSelectionMode.SINGLE,
                McqStatus.PUBLISHED,
                null,
                List.of(
                        new OptionSeed("$O(V + E)$", false),
                        new OptionSeed("$O((V + E) \\log V)$", true),
                        new OptionSeed("$O(V^3)$", false),
                        new OptionSeed("$O(E^2)$", false)));

        Mcq q5 = ensureMcq(
                numberSystem.getId(),
                "Select all prime numbers below 10.",
                "The primes below 10 are 2, 3, 5, and 7. Note that 1 and 9 are not prime.",
                McqDifficulty.EASY,
                McqSelectionMode.MULTI,
                McqStatus.PUBLISHED,
                null,
                List.of(
                        new OptionSeed("2", true),
                        new OptionSeed("3", true),
                        new OptionSeed("5", true),
                        new OptionSeed("9", false)));

        ensureMcq(
                profitLoss.getId(),
                "Draft question: not ready for publishing.",
                "Draft explanation.",
                McqDifficulty.EASY,
                McqSelectionMode.SINGLE,
                McqStatus.DRAFT,
                null,
                List.of(
                        new OptionSeed("Draft A", true),
                        new OptionSeed("Draft B", false)));

        // 5. Assessments (dates refreshed on every re-run)
        Assessment liveAssessment = ensureAssessment(
                "Live Full-Stack Aptitude",
                "Timed evaluation covering aptitude and graph algorithms.",
                "### Instructions\n- Single and multiple choice are graded all-or-nothing.\n- Negative marks apply to wrong answers.",
                45,
                now.minus(5, ChronoUnit.MINUTES),
                now.plus(2, ChronoUnit.HOURS),
                AssessmentStatus.PUBLISHED,
                admin.getId(),
                List.of(
                        new QuestionSpec(q1, new BigDecimal("2.00"), new BigDecimal("0.50")),
                        new QuestionSpec(q2, new BigDecimal("3.00"), new BigDecimal("1.00")),
                        new QuestionSpec(q3, new BigDecimal("2.00"), new BigDecimal("0.50")),
                        new QuestionSpec(q4, new BigDecimal("2.00"), new BigDecimal("0.50"))),
                now);

        Assessment quickAssessment = ensureAssessment(
                "Quick 7-Minute Aptitude Sprint",
                "Short 7-minute live sprint for timer and autosave testing.",
                "Answer both questions before the 7-minute timer expires.",
                7,
                now.minus(5, ChronoUnit.MINUTES),
                now.plus(2, ChronoUnit.HOURS),
                AssessmentStatus.PUBLISHED,
                admin.getId(),
                List.of(
                        new QuestionSpec(q1, new BigDecimal("2.00"), new BigDecimal("0.50")),
                        new QuestionSpec(q5, new BigDecimal("3.00"), BigDecimal.ZERO)),
                now);

        Assessment upcomingAssessment = ensureAssessment(
                "Upcoming Algorithms Screening",
                "Scheduled for tomorrow.",
                "Opens tomorrow.",
                60,
                now.plus(1, ChronoUnit.DAYS),
                now.plus(2, ChronoUnit.DAYS),
                AssessmentStatus.PUBLISHED,
                admin.getId(),
                List.of(
                        new QuestionSpec(q3, new BigDecimal("2.00"), new BigDecimal("0.50")),
                        new QuestionSpec(q4, new BigDecimal("3.00"), new BigDecimal("1.00")),
                        new QuestionSpec(q5, new BigDecimal("2.00"), BigDecimal.ZERO)),
                now);

        Assessment completedAssessment = ensureAssessment(
                "Completed Aptitude Evaluation",
                "Ended assessment with released results for review testing.",
                "Results are released immediately after window close.",
                30,
                now.minus(2, ChronoUnit.DAYS),
                now.minus(1, ChronoUnit.HOURS),
                AssessmentStatus.PUBLISHED,
                admin.getId(),
                List.of(
                        new QuestionSpec(q1, new BigDecimal("2.00"), new BigDecimal("0.50")),
                        new QuestionSpec(q2, new BigDecimal("3.00"), new BigDecimal("0.50")),
                        new QuestionSpec(q3, new BigDecimal("2.00"), new BigDecimal("0.50"))),
                now);

        ensureAssessment(
                "Draft Question Bank Review",
                "Unpublished draft assessment.",
                null,
                20,
                null,
                null,
                AssessmentStatus.DRAFT,
                admin.getId(),
                List.of(
                        new QuestionSpec(q1, new BigDecimal("2.00"), BigDecimal.ZERO),
                        new QuestionSpec(q5, new BigDecimal("2.00"), BigDecimal.ZERO)),
                now);

        // 6. Invitations (marked SENT directly — zero outbox emails)
        List<User> coreCandidates = List.of(cand1, cand2, cand3);
        for (Assessment assessment : List.of(liveAssessment, quickAssessment, upcomingAssessment, completedAssessment)) {
            for (User c : coreCandidates) {
                ensureSentInvitation(assessment.getId(), c.getEmail(), admin.getId(), now);
            }
        }
        if (!loadUsers.isEmpty()) {
            List<String> loadEmails = loadUsers.stream().map(User::getEmail).toList();
            for (Assessment target : List.of(liveAssessment, quickAssessment)) {
                java.util.Set<String> alreadyInvited = invitationRepository
                        .findByAssessmentIdAndLowerEmailIn(target.getId(), loadEmails)
                        .stream()
                        .map(inv -> inv.getEmail().toLowerCase(Locale.ROOT))
                        .collect(java.util.stream.Collectors.toSet());
                List<AssessmentInvitation> toInvite = new ArrayList<>();
                for (String email : loadEmails) {
                    if (!alreadyInvited.contains(email)) {
                        AssessmentInvitation inv = new AssessmentInvitation();
                        inv.setAssessmentId(target.getId());
                        inv.setEmail(email);
                        inv.setInvitedBy(admin.getId());
                        inv.setInvitedAt(now);
                        inv.setDeliveryStatus(InvitationDeliveryStatus.SENT);
                        inv.setLastSentAt(now);
                        toInvite.add(inv);
                    }
                }
                if (!toInvite.isEmpty()) {
                    invitationRepository.saveAll(toInvite);
                    invitationRepository.flush();
                }
            }
        }

        // 7. Attempts
        List<AttemptScoreInfo> finishedScores = new ArrayList<>();

        // cand1 on liveAssessment: IN_PROGRESS with 1 saved answer (Q1 correct)
        ensureInProgressAttemptWithOneSavedAnswer(liveAssessment, cand1, now);

        // cand1 on completedAssessment: SUBMITTED (Q1 correct +2.00, Q2 wrong -0.50, Q3 unanswered 0.00 -> 1.50 / 7.00)
        Attempt c1Completed = ensureFinishedAttempt(
                completedAssessment, cand1, AttemptStatus.SUBMITTED, admin.getId(), null, now,
                List.of(0, 1)); // Q1 index 0 -> correct, Q2 index 1 -> partial/wrong
        finishedScores.add(new AttemptScoreInfo(
                cand1.getEmail(), completedAssessment.getTitle(), c1Completed.getStatus(),
                c1Completed.getScore(), c1Completed.getMaxScore()));

        // cand2 on liveAssessment: SUBMITTED (Q1 correct +2.00, Q2 all-correct +3.00, Q3 wrong -0.50, Q4 unanswered -> 4.50 / 9.00)
        Attempt c2Live = ensureFinishedAttempt(
                liveAssessment, cand2, AttemptStatus.SUBMITTED, admin.getId(), null, now,
                List.of(0, 2, 1));
        finishedScores.add(new AttemptScoreInfo(
                cand2.getEmail(), liveAssessment.getTitle(), c2Live.getStatus(),
                c2Live.getScore(), c2Live.getMaxScore()));

        // cand2 on completedAssessment: TERMINATED (Q1 correct +2.00 -> 2.00 / 7.00)
        Attempt c2Completed = ensureFinishedAttempt(
                completedAssessment, cand2, AttemptStatus.TERMINATED, admin.getId(),
                "Proctor test termination", now,
                List.of(0));
        finishedScores.add(new AttemptScoreInfo(
                cand2.getEmail(), completedAssessment.getTitle(), c2Completed.getStatus(),
                c2Completed.getScore(), c2Completed.getMaxScore()));

        return new SeedSummary(
                admin.getEmail(),
                coreCandidates.stream().map(User::getEmail).toList(),
                loadUsers.size(),
                diagramFile.id(),
                finishedScores);
    }

    private User ensureUser(String email, String fullName, String encodedPassword, Role role) {
        return userRepository.findByEmailIgnoreCase(email).orElseGet(() -> {
            User user = new User();
            user.setEmail(email);
            user.setFullName(fullName);
            user.setPasswordHash(encodedPassword);
            user.setRole(role);
            user.setEmailVerified(true);
            user.setEnabled(true);
            return userRepository.saveAndFlush(user);
        });
    }

    private Topic ensureTopic(String name, String slug, UUID parentId) {
        return topicRepository.findBySlugIgnoreCase(slug).orElseGet(() -> {
            Topic topic = new Topic();
            topic.setName(name);
            topic.setSlug(slug);
            topic.setParentId(parentId);
            topic.setDepth((short) (parentId == null ? 0 : 1));
            return topicRepository.saveAndFlush(topic);
        });
    }

    private Mcq ensureMcq(
            UUID topicId,
            String promptMarkdown,
            String explanationMarkdown,
            McqDifficulty difficulty,
            McqSelectionMode selectionMode,
            McqStatus status,
            UUID mediaFileId,
            List<OptionSeed> options) {
        return mcqRepository.findAll().stream()
                .filter(m -> m.getPromptMarkdown().equals(promptMarkdown))
                .findFirst()
                .orElseGet(() -> {
                    Mcq mcq = new Mcq();
                    mcq.setTopicId(topicId);
                    mcq.setPromptMarkdown(promptMarkdown);
                    mcq.setExplanationMarkdown(explanationMarkdown);
                    mcq.setDifficulty(difficulty);
                    mcq.setSelectionMode(selectionMode);
                    mcq.setStatus(status);
                    List<McqOption> optionEntities = new ArrayList<>();
                    for (int i = 0; i < options.size(); i++) {
                        McqOption opt = new McqOption();
                        opt.setOptionOrder(i);
                        opt.setLabelMarkdown(options.get(i).label());
                        opt.setCorrect(options.get(i).correct());
                        optionEntities.add(opt);
                    }
                    mcq.replaceOptions(optionEntities);
                    Mcq saved = mcqRepository.saveAndFlush(mcq);
                    if (mediaFileId != null) {
                        mcqMediaRefRepository.saveAndFlush(
                                new McqMediaRef(new McqMediaRefId(saved.getId(), mediaFileId)));
                    }
                    return saved;
                });
    }

    private Assessment ensureAssessment(
            String title,
            String description,
            String instructionsMarkdown,
            int durationMinutes,
            Instant startsAt,
            Instant endsAt,
            AssessmentStatus targetStatus,
            UUID adminId,
            List<QuestionSpec> specs,
            Instant now) {
        Assessment existing = assessmentRepository.findAll().stream()
                .filter(a -> a.getTitle().equals(title))
                .findFirst()
                .orElse(null);

        if (existing != null) {
            existing.setStartsAt(startsAt);
            existing.setEndsAt(endsAt);
            if (targetStatus == AssessmentStatus.PUBLISHED && existing.getPublishedAt() == null) {
                existing.setPublishedAt(now.minus(10, ChronoUnit.MINUTES));
            }
            return assessmentRepository.saveAndFlush(existing);
        }

        Assessment assessment = new Assessment();
        assessment.setTitle(title);
        assessment.setDescription(description);
        assessment.setInstructionsMarkdown(instructionsMarkdown);
        assessment.setDurationMinutes(durationMinutes);
        assessment.setStartsAt(startsAt);
        assessment.setEndsAt(endsAt);
        assessment.setStatus(targetStatus);
        assessment.setCreatedBy(adminId);
        if (targetStatus == AssessmentStatus.PUBLISHED) {
            assessment.setPublishedAt(now.minus(10, ChronoUnit.MINUTES));
        }
        Assessment saved = assessmentRepository.saveAndFlush(assessment);

        for (int i = 0; i < specs.size(); i++) {
            QuestionSpec spec = specs.get(i);
            AssessmentQuestion aq = new AssessmentQuestion();
            aq.setAssessmentId(saved.getId());
            aq.setMcqId(spec.mcq().getId());
            aq.setQuestionOrder(i);
            aq.setMarks(spec.marks());
            aq.setNegativeMarks(spec.negativeMarks());
            assessmentQuestionRepository.saveAndFlush(aq);

            if (targetStatus == AssessmentStatus.PUBLISHED) {
                AssessmentQuestionSnapshot snap = new AssessmentQuestionSnapshot();
                snap.setAssessmentId(saved.getId());
                snap.setSourceMcqId(spec.mcq().getId());
                snap.setQuestionOrder(i);
                snap.setMarks(spec.marks());
                snap.setNegativeMarks(spec.negativeMarks());
                snap.setPromptMarkdown(spec.mcq().getPromptMarkdown());
                snap.setExplanationMarkdown(spec.mcq().getExplanationMarkdown());
                snap.setDifficulty(spec.mcq().getDifficulty());
                snap.setSelectionMode(spec.mcq().getSelectionMode());
                List<AssessmentOptionSnapshot> snapOpts = new ArrayList<>();
                for (McqOption opt : spec.mcq().getOptions()) {
                    AssessmentOptionSnapshot so = new AssessmentOptionSnapshot();
                    so.setOptionOrder(opt.getOptionOrder());
                    so.setLabelMarkdown(opt.getLabelMarkdown());
                    so.setCorrect(opt.isCorrect());
                    snapOpts.add(so);
                }
                snap.replaceOptions(snapOpts);
                AssessmentQuestionSnapshot savedSnap = snapshotRepository.saveAndFlush(snap);
                for (UUID fileId : mcqMediaRefRepository.findFileIdsByMcqId(spec.mcq().getId())) {
                    snapshotMediaRefRepository.saveAndFlush(new AssessmentQuestionMediaRef(
                            new AssessmentQuestionMediaRefId(savedSnap.getId(), fileId)));
                }
            }
        }
        return saved;
    }

    private void ensureSentInvitation(UUID assessmentId, String email, UUID adminId, Instant now) {
        String lower = email.trim().toLowerCase(Locale.ROOT);
        if (!invitationRepository.findByAssessmentIdAndLowerEmailIn(assessmentId, List.of(lower)).isEmpty()) {
            return;
        }
        AssessmentInvitation inv = new AssessmentInvitation();
        inv.setAssessmentId(assessmentId);
        inv.setEmail(lower);
        inv.setInvitedBy(adminId);
        inv.setInvitedAt(now);
        inv.setDeliveryStatus(InvitationDeliveryStatus.SENT);
        inv.setLastSentAt(now);
        invitationRepository.saveAndFlush(inv);
    }

    private void ensureInProgressAttemptWithOneSavedAnswer(Assessment assessment, User candidate, Instant now) {
        Attempt existing = attemptRepository
                .findActiveByAssessmentIdAndUserId(assessment.getId(), candidate.getId())
                .orElse(null);
        Instant refreshedDeadline = now.plus(assessment.getDurationMinutes(), ChronoUnit.MINUTES);
        if (existing != null) {
            if (existing.getStatus() == AttemptStatus.IN_PROGRESS) {
                existing.setDeadlineAt(refreshedDeadline);
                attemptRepository.saveAndFlush(existing);
            }
            return;
        }

        Attempt attempt = new Attempt();
        attempt.setAssessmentId(assessment.getId());
        attempt.setUserId(candidate.getId());
        attempt.setCandidateEmail(candidate.getEmail());
        attempt.setAttemptNumber(1);
        attempt.setStatus(AttemptStatus.IN_PROGRESS);
        attempt.setStartedAt(now);
        attempt.setDeadlineAt(refreshedDeadline);
        attempt.setActiveSessionId(UUID.randomUUID());
        attempt.setSessionEpoch(1L);
        Attempt saved = attemptRepository.saveAndFlush(attempt);

        List<AssessmentQuestionSnapshot> snaps =
                snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(assessment.getId());
        if (!snaps.isEmpty()) {
            AssessmentQuestionSnapshot firstQ = snaps.getFirst();
            UUID correctOptId = firstQ.getOptions().stream()
                    .filter(AssessmentOptionSnapshot::isCorrect)
                    .findFirst()
                    .orElse(firstQ.getOptions().getFirst())
                    .getId();
            AttemptAnswer answer = new AttemptAnswer();
            answer.setAttemptId(saved.getId());
            answer.setAssessmentId(assessment.getId());
            answer.setQuestionSnapshotId(firstQ.getId());
            answer.setQuestionType(QuestionType.MCQ);
            answer.setAnswerPayload("{\"selectedOptionIds\":[\"" + correctOptId + "\"]}");
            answer.setSessionEpoch(1L);
            answer.setClientSeq(1L);
            answer.setGradingStatus(AnswerGradingStatus.PENDING);
            attemptAnswerRepository.saveAndFlush(answer);
        }
    }

    private Attempt ensureFinishedAttempt(
            Assessment assessment,
            User candidate,
            AttemptStatus targetStatus,
            UUID adminId,
            String terminationReason,
            Instant now,
            List<Integer> questionOutcomeModes) {
        Attempt existing = attemptRepository
                .findActiveByAssessmentIdAndUserId(assessment.getId(), candidate.getId())
                .orElse(null);
        if (existing != null) {
            return existing;
        }

        Instant startedAt = assessment.getStartsAt() != null
                ? assessment.getStartsAt().plus(2, ChronoUnit.MINUTES)
                : now.minus(30, ChronoUnit.MINUTES);
        Instant finalizedAt = startedAt.plus(10, ChronoUnit.MINUTES);

        Attempt attempt = new Attempt();
        attempt.setAssessmentId(assessment.getId());
        attempt.setUserId(candidate.getId());
        attempt.setCandidateEmail(candidate.getEmail());
        attempt.setAttemptNumber(1);
        attempt.setStatus(targetStatus);
        attempt.setStartedAt(startedAt);
        attempt.setDeadlineAt(startedAt.plus(assessment.getDurationMinutes(), ChronoUnit.MINUTES));
        attempt.setFinalizedAt(finalizedAt);
        attempt.setActiveSessionId(null);
        attempt.setSessionEpoch(1L);
        if (targetStatus == AttemptStatus.SUBMITTED) {
            attempt.setSubmittedAt(finalizedAt);
        } else if (targetStatus == AttemptStatus.TERMINATED) {
            attempt.setTerminatedAt(finalizedAt);
            attempt.setTerminatedBy(adminId);
            attempt.setTerminationReason(terminationReason);
        }
        Attempt saved = attemptRepository.saveAndFlush(attempt);

        List<AssessmentQuestionSnapshot> snaps =
                snapshotRepository.findWithOptionsByAssessmentIdOrderByQuestionOrderAsc(assessment.getId());
        List<AttemptAnswer> answers = new ArrayList<>();
        for (int i = 0; i < Math.min(questionOutcomeModes.size(), snaps.size()); i++) {
            AssessmentQuestionSnapshot q = snaps.get(i);
            int mode = questionOutcomeModes.get(i);
            List<UUID> selectedIds;
            if (mode == 0 || mode == 2) {
                selectedIds = q.getOptions().stream()
                        .filter(AssessmentOptionSnapshot::isCorrect)
                        .map(AssessmentOptionSnapshot::getId)
                        .toList();
            } else {
                selectedIds = q.getOptions().stream()
                        .filter(o -> !o.isCorrect())
                        .findFirst()
                        .map(o -> List.of(o.getId()))
                        .orElse(List.of());
            }
            String jsonIds = selectedIds.stream()
                    .map(id -> "\"" + id + "\"")
                    .collect(java.util.stream.Collectors.joining(",", "[", "]"));

            AttemptAnswer ans = new AttemptAnswer();
            ans.setAttemptId(saved.getId());
            ans.setAssessmentId(assessment.getId());
            ans.setQuestionSnapshotId(q.getId());
            ans.setQuestionType(QuestionType.MCQ);
            ans.setAnswerPayload("{\"selectedOptionIds\":" + jsonIds + "}");
            ans.setSessionEpoch(1L);
            ans.setClientSeq(1L);
            ans.setGradingStatus(AnswerGradingStatus.PENDING);
            answers.add(attemptAnswerRepository.saveAndFlush(ans));
        }

        AttemptScoreSummary summary = scoringService.scoreAttempt(snaps, answers);
        attemptAnswerRepository.batchUpdateGradingResults(summary.answerUpdates(), finalizedAt);
        saved.setScore(summary.totalScore());
        saved.setMaxScore(summary.maxScore());
        return attemptRepository.saveAndFlush(saved);
    }

    private static byte[] generateSampleDiagramPng() {
        BufferedImage image = new BufferedImage(160, 60, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(248, 250, 252));
        g.fillRect(0, 0, 160, 60);
        g.setColor(new Color(219, 39, 119));
        g.drawRect(4, 4, 151, 51);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        g.drawString("A -> B -> C (BFS)", 20, 34);
        g.dispose();
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", baos);
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate sample PNG", ex);
        }
    }

    private static void printSummary(SeedSummary summary) {
        System.out.println("\n================ StackUp Local Seed Summary ================");
        System.out.println("Admin Login     : " + summary.adminEmail() + " / " + ADMIN_PASSWORD);
        for (String email : summary.candidateEmails()) {
            System.out.println("Candidate Login : " + email + " / " + CANDIDATE_PASSWORD);
        }
        if (summary.loadCandidateCount() > 0) {
            System.out.printf("Load Candidates : load-001@stackup.local .. load-%03d@stackup.local / %s%n",
                    summary.loadCandidateCount(), CANDIDATE_PASSWORD);
        }
        System.out.println("Sample Image ID : file:" + summary.diagramFileId());
        System.out.println("Finished Attempt Expected Scores:");
        for (AttemptScoreInfo info : summary.finishedScores()) {
            System.out.printf("  - %s | %s | %s | score = %s / %s%n",
                    info.candidateEmail(),
                    info.assessmentTitle(),
                    info.status(),
                    info.score(),
                    info.maxScore());
        }
        System.out.println("============================================================\n");
    }

    private record OptionSeed(String label, boolean correct) {
    }

    private record QuestionSpec(Mcq mcq, BigDecimal marks, BigDecimal negativeMarks) {
    }

    private record AttemptScoreInfo(
            String candidateEmail,
            String assessmentTitle,
            AttemptStatus status,
            BigDecimal score,
            BigDecimal maxScore) {
    }

    private record SeedSummary(
            String adminEmail,
            List<String> candidateEmails,
            int loadCandidateCount,
            UUID diagramFileId,
            List<AttemptScoreInfo> finishedScores) {
    }
}
