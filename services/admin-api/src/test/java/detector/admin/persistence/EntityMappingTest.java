package detector.admin.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.PostgresContainerConfiguration;
import detector.admin.application.port.ChampionStatePort.RecordedChampion;
import detector.admin.persistence.core.AcquisitionChannel;
import detector.admin.persistence.core.AppSetting;
import detector.admin.persistence.core.AppSettingRepository;
import detector.admin.persistence.core.AppUser;
import detector.admin.persistence.core.AppUserRepository;
import detector.admin.persistence.core.AuditLog;
import detector.admin.persistence.core.AuditLogRepository;
import detector.admin.persistence.core.CheckCode;
import detector.admin.persistence.core.CheckSource;
import detector.admin.persistence.core.CheckStatus;
import detector.admin.persistence.core.Domain;
import detector.admin.persistence.core.DomainRepository;
import detector.admin.persistence.core.FeatureSchema;
import detector.admin.persistence.core.FeatureSchemaRepository;
import detector.admin.persistence.core.LoginAttempt;
import detector.admin.persistence.core.LoginAttemptId;
import detector.admin.persistence.core.LoginAttemptRepository;
import detector.admin.persistence.core.RejectionReason;
import detector.admin.persistence.core.Sample;
import detector.admin.persistence.core.SampleCheck;
import detector.admin.persistence.core.SampleCheckId;
import detector.admin.persistence.core.SampleCheckRepository;
import detector.admin.persistence.core.SampleFeatures;
import detector.admin.persistence.core.SampleFeaturesId;
import detector.admin.persistence.core.SampleFeaturesRepository;
import detector.admin.persistence.core.SampleLabel;
import detector.admin.persistence.core.SampleLineage;
import detector.admin.persistence.core.SampleLineageRepository;
import detector.admin.persistence.core.SampleRepository;
import detector.admin.persistence.core.SampleStatus;
import detector.admin.persistence.core.SampleText;
import detector.admin.persistence.core.SampleTextRepository;
import detector.admin.persistence.core.UserRole;
import detector.admin.persistence.ml.BatchState;
import detector.admin.persistence.ml.DatasetSnapshot;
import detector.admin.persistence.ml.DatasetSnapshotMember;
import detector.admin.persistence.ml.DatasetSnapshotMemberId;
import detector.admin.persistence.ml.DatasetSnapshotMemberRepository;
import detector.admin.persistence.ml.DatasetSnapshotRepository;
import detector.admin.persistence.ml.EvaluationMetric;
import detector.admin.persistence.ml.EvaluationMetricRepository;
import detector.admin.persistence.ml.EvaluationReport;
import detector.admin.persistence.ml.EvaluationReportRepository;
import detector.admin.persistence.ml.EventSource;
import detector.admin.persistence.ml.ExcludedReason;
import detector.admin.persistence.ml.JobEvent;
import detector.admin.persistence.ml.JobEventRepository;
import detector.admin.persistence.ml.LlmCatalog;
import detector.admin.persistence.ml.LlmCatalogRepository;
import detector.admin.persistence.ml.ModelPromotion;
import detector.admin.persistence.ml.ModelPromotionRepository;
import detector.admin.persistence.ml.ModelRegistry;
import detector.admin.persistence.ml.ModelRegistryRepository;
import detector.admin.persistence.ml.ModelStatus;
import detector.admin.persistence.ml.PipelineJob;
import detector.admin.persistence.ml.PipelineJobRepository;
import detector.admin.persistence.ml.PipelineRun;
import detector.admin.persistence.ml.PipelineRunInput;
import detector.admin.persistence.ml.PipelineRunInputId;
import detector.admin.persistence.ml.PipelineRunInputRepository;
import detector.admin.persistence.ml.PipelineRunRepository;
import detector.admin.persistence.ml.PipelineStep;
import detector.admin.persistence.ml.PipelineStepId;
import detector.admin.persistence.ml.PipelineStepRepository;
import detector.admin.persistence.ml.PromotionKind;
import detector.admin.persistence.ml.PromotionStatus;
import detector.admin.persistence.ml.PromotionStep;
import detector.admin.persistence.ml.PromptMode;
import detector.admin.persistence.ml.PromptTemplate;
import detector.admin.persistence.ml.PromptTemplateRepository;
import detector.admin.persistence.ml.QueueKind;
import detector.admin.persistence.ml.RunStatus;
import detector.admin.persistence.ml.SliceType;
import detector.admin.persistence.ml.SnapshotPurpose;
import detector.admin.persistence.ml.Split;
import detector.admin.persistence.ml.StepCode;
import detector.admin.persistence.ml.StepState;
import detector.admin.persistence.obs.DriftWeeklySummary;
import detector.admin.persistence.obs.DriftWeeklySummaryId;
import detector.admin.persistence.obs.DriftWeeklySummaryRepository;
import jakarta.persistence.EntityManager;
import java.net.InetAddress;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Encje JPA na prawdziwym schemacie: każda encja jest zapisywana, odczytywana po wyczyszczeniu kontekstu
 * utrwalania i porównywana pole po polu. Sprawdza typy, których walidacja schematu Hibernate nie obejmuje
 * w pełni: jsonb, char(64), inet, tablice, wyliczenia zapisywane małymi literami, kolumnę generowaną i @Version.
 */
@SpringBootTest
@Import(PostgresContainerConfiguration.class)
@Transactional
class EntityMappingTest {

    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @Autowired ChampionStateAdapter championState;
    @Autowired AppUserRepository users;
    @Autowired LoginAttemptRepository loginAttempts;
    @Autowired AppSettingRepository settings;
    @Autowired AuditLogRepository audit;
    @Autowired DomainRepository domains;
    @Autowired FeatureSchemaRepository featureSchemas;
    @Autowired SampleRepository samples;
    @Autowired SampleTextRepository texts;
    @Autowired SampleCheckRepository checks;
    @Autowired SampleFeaturesRepository features;
    @Autowired SampleLineageRepository lineage;
    @Autowired LlmCatalogRepository generators;
    @Autowired PromptTemplateRepository templates;
    @Autowired PipelineRunRepository runs;
    @Autowired PipelineRunInputRepository runInputs;
    @Autowired PipelineStepRepository steps;
    @Autowired PipelineJobRepository jobs;
    @Autowired JobEventRepository events;
    @Autowired DatasetSnapshotRepository snapshots;
    @Autowired DatasetSnapshotMemberRepository members;
    @Autowired ModelRegistryRepository models;
    @Autowired EvaluationReportRepository reports;
    @Autowired EvaluationMetricRepository metrics;
    @Autowired ModelPromotionRepository promotions;
    @Autowired DriftWeeklySummaryRepository drift;

    private void reload() {
        em.flush();
        em.clear();
    }

    private Sample human() {
        long id = samples.nextId();
        return samples.save(new Sample(id, SampleLabel.HUMAN, AcquisitionChannel.ADMIN_UPLOAD, id, (short) 42));
    }

    private FeatureSchema schemaV2() {
        return featureSchemas.findAll().stream().filter(s -> s.getVersion().equals("2")).findFirst().orElseThrow();
    }

    private LlmCatalog generator() {
        return generators.save(new LlmCatalog("bielik", "11b-v2.3", "Q4_K_M", "llama.cpp",
                "s3://bucket/llm/bielik.gguf", DbFixtures.sha256("gguf"), 6_720_000_000L, "apache-2.0"));
    }

    private PromptTemplate template() {
        return templates.save(new PromptTemplate("kontynuacja-akapitu", 2, PromptMode.CONTINUATION, "Kontynuuj: {tekst}"));
    }

    private PipelineRun run() {
        return runs.save(new PipelineRun(QueueKind.SPOT, generator().getId(), template().getId(), UUID.randomUUID()));
    }

    private ModelRegistry model(String version, ModelStatus status) {
        return models.save(new ModelRegistry(version, status, "s3://bucket/models/" + version + "/",
                DbFixtures.sha256(version), schemaV2().getId(), "pl_core_news_md", "3.8.0", "3.1.0", "0.1.0"));
    }

    private DatasetSnapshot testSnapshot() {
        return snapshots.save(new DatasetSnapshot(SnapshotPurpose.TEST, "test-2026-11", schemaV2().getId(),
                "{\"name\": \"holdout-v1-half\"}", "{\"name\": \"group-hash\", \"version\": \"split-v1\"}", 3576));
    }

    @Test
    void usersSettingsAndAudit() throws Exception {
        AppUser user = users.save(new AppUser("Admin", "$argon2id$hash"));
        loginAttempts.save(new LoginAttempt(new LoginAttemptId("admin", InetAddress.getByName("203.0.113.7")), user.getCreatedAt()));
        settings.save(new AppSetting("test.flag", "{\"enabled\": true}", "ustawienie testowe"));
        AuditLog entry = audit.save(new AuditLog(user.getId(), "sample.approve", "sample", "101", "{\"from\": \"pending\"}"));
        domains.save(new Domain("poezja", "Poezja"));
        reload();

        AppUser u = users.findByUsernameIgnoreCase("ADMIN").orElseThrow();
        assertThat(u).extracting(AppUser::getUsername, AppUser::getPasswordHash, AppUser::getRole, AppUser::getEnabled,
                AppUser::getFailedAttempts, AppUser::getLockedUntil, AppUser::getLastLoginAt, AppUser::getPasswordChangedAt)
                .containsExactly("Admin", "$argon2id$hash", UserRole.ADMIN, true, 0, null, null, null);

        LoginAttempt attempt = loginAttempts.findById(new LoginAttemptId("admin", InetAddress.getByName("203.0.113.7"))).orElseThrow();
        assertThat(attempt.getId().ip().getHostAddress()).isEqualTo("203.0.113.7");
        assertThat(attempt).extracting(LoginAttempt::getFailedCount, LoginAttempt::getLockedUntil).containsExactly(0, null);
        assertThat(attempt.getWindowStart()).isNotNull();

        AppSetting setting = settings.findById("test.flag").orElseThrow();
        assertThat(setting.getValue()).contains("\"enabled\"");
        assertThat(setting).extracting(AppSetting::getKey, AppSetting::getDescription, AppSetting::getUpdatedBy)
                .containsExactly("test.flag", "ustawienie testowe", null);
        assertThat(setting.getUpdatedAt()).isNotNull();
        // Tekst JSON trafia do jsonb jako obiekt, a nie jako napis JSON.
        assertThat(jdbc.queryForObject("SELECT jsonb_typeof(value) FROM core.app_setting WHERE key = 'test.flag'", String.class))
                .isEqualTo("object");

        AuditLog a = audit.findById(entry.getId()).orElseThrow();
        assertThat(a).extracting(AuditLog::getActorUserId, AuditLog::getAction, AuditLog::getTargetType, AuditLog::getTargetId)
                .containsExactly(u.getId(), "sample.approve", "sample", "101");
        assertThat(a.getDetails()).contains("pending");
        assertThat(a.getAt()).isNotNull();

        assertThat(domains.findById("poezja").orElseThrow()).extracting(Domain::getCode, Domain::getLabelPl, Domain::getActive)
                .containsExactly("poezja", "Poezja", true);
    }

    @Test
    void featureSchemaIsReadWithItsOrderedNames() {
        FeatureSchema v2 = schemaV2();
        assertThat(v2.getFeatureNames()).hasSize(38).startsWith("Token_Count", "Char_Length").endsWith("MSE_Entropy_Variance");
        assertThat(v2).extracting(FeatureSchema::getFeatureCount, FeatureSchema::getSpacyModel)
                .containsExactly((short) 38, "pl_core_news_md");
    }

    @Test
    void samplesTextsChecksFeaturesAndLineage() {
        Sample human = human();
        long aiId = samples.nextId();
        samples.save(new Sample(aiId, SampleLabel.AI, AcquisitionChannel.PIPELINE, human.getId(), (short) 42));
        String text = "Zażółć gęślą jaźń 😀";
        texts.save(new SampleText(human.getId(), text, DbFixtures.sha256(text), text.codePointCount(0, text.length())));
        checks.save(new SampleCheck(new SampleCheckId(human.getId(), CheckCode.TOKEN_RANGE), CheckStatus.WARNING, CheckSource.AUTO));
        double[] vector = new double[38];
        vector[0] = 512;
        vector[37] = 0.125;
        features.save(new SampleFeatures(new SampleFeaturesId(human.getId(), schemaV2().getId()), (short) 38, vector));
        lineage.save(new SampleLineage(aiId, human.getId(), generator().getId(), template().getId(), 20261210L, (short) 2));
        reload();

        Sample h = samples.findById(human.getId()).orElseThrow();
        assertThat(h.isNew()).isFalse();
        assertThat(h).extracting(Sample::getLabel, Sample::getStatus, Sample::getAcquisitionChannel, Sample::getGroupId,
                Sample::getSplitBucket, Sample::getDomainCode, Sample::getSourceRef, Sample::getLicense, Sample::getNote,
                Sample::getTokenCount, Sample::getTokenCountExact, Sample::getCreatedBy, Sample::getReviewedAt,
                Sample::getReviewedBy, Sample::getRejectionReason, Sample::getRejectionComment)
                .containsExactly(SampleLabel.HUMAN, SampleStatus.PENDING, AcquisitionChannel.ADMIN_UPLOAD, h.getId(),
                        (short) 42, null, null, null, null, null, false, null, null, null, null, null);
        assertThat(h.getCreatedAt()).isNotNull();
        assertThat(samples.findById(aiId).orElseThrow().getGroupId()).isEqualTo(human.getId());
        // Wyliczenia małymi literami, jak w modelu danych i kontraktach R01.
        assertThat(jdbc.queryForList("SELECT label || '/' || acquisition_channel || '/' || status FROM core.sample ORDER BY id",
                String.class)).containsExactly("human/admin_upload/pending", "ai/pipeline/pending");

        SampleText t = texts.findByTextSha256(DbFixtures.sha256(text)).orElseThrow();
        assertThat(t).extracting(SampleText::getSampleId, SampleText::getRawText, SampleText::getCharCount)
                .containsExactly(human.getId(), text, 19);
        assertThat(t.getTextSha256()).hasSize(64);

        SampleCheck c = checks.findById(new SampleCheckId(human.getId(), CheckCode.TOKEN_RANGE)).orElseThrow();
        assertThat(c).extracting(SampleCheck::getStatus, SampleCheck::getSource, SampleCheck::getDetail,
                SampleCheck::getCheckedBy, SampleCheck::getRunId).containsExactly(CheckStatus.WARNING, CheckSource.AUTO, null, null, null);
        assertThat(c.getCheckedAt()).isNotNull();
        assertThat(c.getId().checkCode()).isEqualTo(CheckCode.TOKEN_RANGE);

        SampleFeatures f = features.findById(new SampleFeaturesId(human.getId(), schemaV2().getId())).orElseThrow();
        assertThat(f.getFeatureValues()).hasSize(38).startsWith(512.0).endsWith(0.125);
        assertThat(f).extracting(SampleFeatures::getFeatureCount, SampleFeatures::getExtractedInRunId).containsExactly((short) 38, null);

        SampleLineage l = lineage.findById(aiId).orElseThrow();
        assertThat(l).extracting(SampleLineage::getGeneratedSampleId, SampleLineage::getSourceSampleId, SampleLineage::getSeed,
                SampleLineage::getAttempts, SampleLineage::getGeneratedInRunId)
                .containsExactly(aiId, human.getId(), 20261210L, (short) 2, null);
        assertThat(l.getGeneratorId()).isNotNull();
        assertThat(l.getPromptTemplateId()).isNotNull();
        assertThat(l.getGenerationParams()).isEqualTo("{}");
    }

    @Test
    void rejectedSampleReasonIsStoredByName() {
        Sample human = human();
        em.flush();  // id nadany przed zapisem: INSERT czeka w kontekście utrwalania do flush
        jdbc.update("UPDATE core.sample SET status = 'rejected', rejection_reason = 'NOT_POLISH' WHERE id = ?", human.getId());
        reload();
        assertThat(samples.findById(human.getId()).orElseThrow())
                .extracting(Sample::getStatus, Sample::getRejectionReason)
                .containsExactly(SampleStatus.REJECTED, RejectionReason.NOT_POLISH);
    }

    @Test
    void generatorsAndTemplates() {
        LlmCatalog g = generator();
        PromptTemplate t = template();
        reload();

        assertThat(generators.findById(g.getId()).orElseThrow())
                .extracting(LlmCatalog::getFamily, LlmCatalog::getVersion, LlmCatalog::getQuantization, LlmCatalog::getRuntime,
                        LlmCatalog::getS3Uri, LlmCatalog::getSha256, LlmCatalog::getSizeBytes, LlmCatalog::getLicense,
                        LlmCatalog::getHfRepo, LlmCatalog::getHfRevision, LlmCatalog::getActive, LlmCatalog::getAddedBy)
                .containsExactly("bielik", "11b-v2.3", "Q4_K_M", "llama.cpp", "s3://bucket/llm/bielik.gguf",
                        DbFixtures.sha256("gguf"), 6_720_000_000L, "apache-2.0", null, null, true, null);
        assertThat(generators.findById(g.getId()).orElseThrow().getAddedAt()).isNotNull();

        PromptTemplate loaded = templates.findById(t.getId()).orElseThrow();
        assertThat(loaded).extracting(PromptTemplate::getName, PromptTemplate::getVersion, PromptTemplate::getMode,
                PromptTemplate::getTemplateText, PromptTemplate::getParams, PromptTemplate::getActive, PromptTemplate::getCreatedBy)
                .containsExactly("kontynuacja-akapitu", 2, PromptMode.CONTINUATION, "Kontynuuj: {tekst}", "{}", true, null);
        assertThat(loaded.getCreatedAt()).isNotNull();

        // UPDATE obejmuje tylko kolumnę active — inaczej rola tai_app dostałaby „permission denied”.
        loaded.setActive(false);
        reload();
        assertThat(templates.findById(t.getId()).orElseThrow().getActive()).isFalse();
    }

    @Test
    void runsInputsStepsJobsAndEvents() {
        PipelineRun run = run();
        Sample human = human();
        runInputs.save(new PipelineRunInput(new PipelineRunInputId(run.getId(), human.getId())));
        steps.save(new PipelineStep(new PipelineStepId(run.getId(), StepCode.GENERATE)));
        jobs.save(new PipelineJob("b1f0c7e2-2222:1", run.getId(), StepCode.GENERATE, StepCode.GENERATE, QueueKind.SPOT));
        events.save(new JobEvent("c8f9c4b5-76e5", EventSource.BATCH, "Batch Job State Change", "{\"status\": \"RUNNING\"}"));
        reload();

        PipelineRun r = runs.findByIdempotencyKey(run.getIdempotencyKey()).orElseThrow();
        assertThat(r).extracting(PipelineRun::getStatus, PipelineRun::getCurrentStep, PipelineRun::getVersion, PipelineRun::getQueue,
                PipelineRun::getChampionModelIdAtStart, PipelineRun::getRetryOfRunId, PipelineRun::getTrainSnapshotId,
                PipelineRun::getChallengerModelId, PipelineRun::getFailureCode, PipelineRun::getFailureMessage,
                PipelineRun::getCreatedBy, PipelineRun::getFinishedAt)
                .containsExactly(RunStatus.QUEUED, null, 0L, QueueKind.SPOT, null, null, null, null, null, null, null, null);
        assertThat(r.getGeneratorId()).isNotNull();
        assertThat(r.getPromptTemplateId()).isNotNull();
        assertThat(r.getCreatedAt()).isNotNull();

        // @Version: każda zmiana uruchomienia zwiększa version (polling panelu z 204, blokada optymistyczna).
        r.setCurrentStep(StepCode.VALIDATE);
        reload();
        assertThat(runs.findById(run.getId()).orElseThrow()).extracting(PipelineRun::getCurrentStep, PipelineRun::getVersion)
                .containsExactly(StepCode.VALIDATE, 1L);

        assertThat(runInputs.findById(new PipelineRunInputId(run.getId(), human.getId())).orElseThrow())
                .extracting(PipelineRunInput::getIncluded, PipelineRunInput::getExcludedReason).containsExactly(true, null);
        assertThat(ExcludedReason.valueOf("NO_AI_SAMPLE")).isNotNull();

        PipelineStep s = steps.findById(new PipelineStepId(run.getId(), StepCode.GENERATE)).orElseThrow();
        assertThat(s).extracting(PipelineStep::getState, PipelineStep::getAttempt, PipelineStep::getProgressDone,
                PipelineStep::getProgressTotal, PipelineStep::getParamsS3Uri, PipelineStep::getStartedAt, PipelineStep::getFinishedAt)
                .containsExactly(StepState.PENDING, (short) 1, null, null, null, null, null);
        assertThat(s.getId().stepCode()).isEqualTo(StepCode.GENERATE);

        PipelineJob j = jobs.findById("b1f0c7e2-2222:1").orElseThrow();
        assertThat(j).extracting(PipelineJob::getAwsJobId, PipelineJob::getRunId, PipelineJob::getStepCode, PipelineJob::getKind,
                PipelineJob::getQueue, PipelineJob::getState, PipelineJob::getAttempt, PipelineJob::getArraySize,
                PipelineJob::getParentJobId, PipelineJob::getChunkIndex, PipelineJob::getStatusReason, PipelineJob::getLogStream,
                PipelineJob::getStartedAt, PipelineJob::getStoppedAt)
                .containsExactly("b1f0c7e2-2222:1", run.getId(), StepCode.GENERATE, StepCode.GENERATE, QueueKind.SPOT,
                        BatchState.SUBMITTED, (short) 1, null, null, null, null, null, null, null);
        assertThat(j.getCreatedAt()).isNotNull();
        assertThat(j.getUpdatedAt()).isNotNull();

        JobEvent e = events.findById("c8f9c4b5-76e5").orElseThrow();
        assertThat(e).extracting(JobEvent::getEventId, JobEvent::getSource, JobEvent::getRunId, JobEvent::getAwsJobId,
                JobEvent::getType, JobEvent::getEmittedAt, JobEvent::getApplied)
                .containsExactly("c8f9c4b5-76e5", EventSource.BATCH, null, null, "Batch Job State Change", null, false);
        assertThat(e.getPayload()).contains("RUNNING");
        assertThat(e.getReceivedAt()).isNotNull();
    }

    @Test
    void snapshotsModelsEvaluationAndPromotions() {
        DatasetSnapshot snapshot = testSnapshot();
        Sample human = human();
        members.save(new DatasetSnapshotMember(new DatasetSnapshotMemberId(snapshot.getId(), human.getId()), Split.TEST));
        ModelRegistry champion = model("v1.1", ModelStatus.ARCHIVED);
        ModelRegistry challenger = model("v2", ModelStatus.CHALLENGER);
        EvaluationReport report = reports.save(new EvaluationReport(challenger.getId(), snapshot.getId(), true, "[]",
                "s3://bucket/runs/42/evaluate/report.json", DbFixtures.sha256("report")));
        metrics.save(new EvaluationMetric(report.getId(), challenger.getId(), "tpr_at_fpr", SliceType.ALL, null, 3576, 0.884));
        promotions.save(new ModelPromotion(PromotionKind.PROMOTE, champion.getId(), challenger.getId(), UUID.randomUUID()));
        reload();

        DatasetSnapshot s = snapshots.findById(snapshot.getId()).orElseThrow();
        assertThat(s).extracting(DatasetSnapshot::getPurpose, DatasetSnapshot::getName, DatasetSnapshot::getSampleCount,
                DatasetSnapshot::getManifestS3Uri, DatasetSnapshot::getManifestSha256, DatasetSnapshot::getFeaturesS3Uri,
                DatasetSnapshot::getFeaturesSha256, DatasetSnapshot::getCounts, DatasetSnapshot::getCreatedInRunId,
                DatasetSnapshot::getCreatedBy, DatasetSnapshot::getFrozenAt, DatasetSnapshot::getRetiredAt)
                .containsExactly(SnapshotPurpose.TEST, "test-2026-11", 3576, null, null, null, null, "{}", null, null, null, null);
        assertThat(s.getFeatureSchemaId()).isEqualTo(schemaV2().getId());
        assertThat(s.getPoolPolicy()).contains("holdout-v1-half");
        assertThat(s.getSplitPolicy()).contains("split-v1");
        assertThat(s.getCreatedAt()).isNotNull();

        assertThat(members.findById(new DatasetSnapshotMemberId(snapshot.getId(), human.getId())).orElseThrow().getSplit())
                .isEqualTo(Split.TEST);

        ModelRegistry m = models.findByModelVersion("v2").orElseThrow();
        assertThat(m).extracting(ModelRegistry::getStatus, ModelRegistry::getArtifactS3Uri, ModelRegistry::getModelSha256,
                ModelRegistry::getTrainSnapshotId, ModelRegistry::getPipelineRunId, ModelRegistry::getSpacyModel,
                ModelRegistry::getSpacyVersion, ModelRegistry::getXgboostVersion, ModelRegistry::getFeaturesPackageVersion,
                ModelRegistry::getGitCommit, ModelRegistry::getHyperparameters, ModelRegistry::getTrainMetrics,
                ModelRegistry::getLambdaVersion, ModelRegistry::getRejectedAt, ModelRegistry::getRejectedReason)
                .containsExactly(ModelStatus.CHALLENGER, "s3://bucket/models/v2/", DbFixtures.sha256("v2"), null, null,
                        "pl_core_news_md", "3.8.0", "3.1.0", "0.1.0", null, "{}", "{}", null, null, null);
        assertThat(m.getFeatureSchemaId()).isNotNull();
        assertThat(m.getCreatedAt()).isNotNull();
        assertThat(m.getModelVersion()).isEqualTo("v2");

        EvaluationReport r = reports.findById(report.getId()).orElseThrow();
        assertThat(r).extracting(EvaluationReport::getRunId, EvaluationReport::getChampionModelId,
                EvaluationReport::getChallengerModelId, EvaluationReport::getTestSnapshotId, EvaluationReport::getPromotable,
                EvaluationReport::getGates, EvaluationReport::getReportS3Uri, EvaluationReport::getReportSha256)
                .containsExactly(null, null, challenger.getId(), snapshot.getId(), true, "[]",
                        "s3://bucket/runs/42/evaluate/report.json", DbFixtures.sha256("report"));
        assertThat(r.getCreatedAt()).isNotNull();

        EvaluationMetric metric = metrics.findAll().getFirst();
        assertThat(metric).extracting(EvaluationMetric::getReportId, EvaluationMetric::getModelId, EvaluationMetric::getMetricName,
                EvaluationMetric::getSliceType, EvaluationMetric::getSliceValue, EvaluationMetric::getN, EvaluationMetric::getValue,
                EvaluationMetric::getCiLow, EvaluationMetric::getCiHigh)
                .containsExactly(report.getId(), challenger.getId(), "tpr_at_fpr", SliceType.ALL, null, 3576, 0.884, null, null);
        assertThat(metric.getId()).isNotNull();

        ModelPromotion p = promotions.findAll().getFirst();
        assertThat(p).extracting(ModelPromotion::getKind, ModelPromotion::getFromModelId, ModelPromotion::getToModelId,
                ModelPromotion::getRunId, ModelPromotion::getStep, ModelPromotion::getStatus, ModelPromotion::getLambdaVersion,
                ModelPromotion::getReason, ModelPromotion::getError, ModelPromotion::getActorUserId, ModelPromotion::getFinishedAt)
                .containsExactly(PromotionKind.PROMOTE, champion.getId(), challenger.getId(), null, PromotionStep.CREATING_VERSION,
                        PromotionStatus.RUNNING, null, null, null, null, null);
        assertThat(p.getIdempotencyKey()).isNotNull();
        assertThat(p.getStartedAt()).isNotNull();
    }

    @Test
    void driftSummaryReadsTheGeneratedOodRate() {
        DriftWeeklySummaryId id = new DriftWeeklySummaryId("v1.1", LocalDate.of(2026, 11, 30));
        drift.save(new DriftWeeklySummary(id, 200L, 30L, new int[] {20, 20, 20, 20, 20, 20, 20, 20, 20, 20}));
        reload();

        DriftWeeklySummary d = drift.findById(id).orElseThrow();
        assertThat(d).extracting(DriftWeeklySummary::getRequestCount, DriftWeeklySummary::getOodCount, DriftWeeklySummary::getOodRate,
                DriftWeeklySummary::getTopOodFeatures, DriftWeeklySummary::getFeaturePsi)
                .containsExactly(200L, 30L, 0.15, "[]", "{}");
        assertThat(d.getPredictionHistogram()).hasSize(10).containsOnly(20);
        assertThat(d.getComputedAt()).isNotNull();
        assertThat(d.getId().weekStart()).isEqualTo(LocalDate.of(2026, 11, 30));
    }

    @Test
    void championStateIsEmptyWithoutChampion() {
        assertThat(championState.recordedChampion()).isEmpty();
    }

    @Test
    void championStateComesFromTheModelRegistry() {
        model("v1.1", ModelStatus.ARCHIVED);
        jdbc.update("UPDATE ml.model_registry SET status = 'champion', lambda_version = 7 WHERE model_version = 'v1.1'");
        reload();
        assertThat(championState.recordedChampion()).contains(new RecordedChampion("7", "s3://bucket/models/v1.1/"));
    }
}
