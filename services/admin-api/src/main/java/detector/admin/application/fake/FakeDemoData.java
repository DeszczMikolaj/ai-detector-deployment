package detector.admin.application.fake;

import detector.admin.application.port.JobQueue;
import detector.admin.application.port.StartRun;
import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.Calibration;
import detector.admin.application.view.CalibrationBin;
import detector.admin.application.view.CheckCode;
import detector.admin.application.view.CheckResult;
import detector.admin.application.view.CheckSource;
import detector.admin.application.view.CheckStatus;
import detector.admin.application.view.ConfusionMatrix;
import detector.admin.application.view.DatasetSummary;
import detector.admin.application.view.EvaluationReport;
import detector.admin.application.view.GateResult;
import detector.admin.application.view.GeneratorShare;
import detector.admin.application.view.GlobalImportance;
import detector.admin.application.view.LineageRow;
import detector.admin.application.view.LlmCatalogEntry;
import detector.admin.application.view.MetricComparison;
import detector.admin.application.view.ModelStatus;
import detector.admin.application.view.Rejection;
import detector.admin.application.view.RejectionReason;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.SampleStatus;
import detector.admin.application.view.SampleType;
import detector.admin.application.view.SliceComparison;
import detector.admin.application.view.SliceType;
import java.util.List;
import java.util.Map;

/**
 * Dane demonstracyjne atrap: polskie próbki (teksty wymyślone na potrzeby demo), dwa modele (v1 — były champion,
 * v2 — champion), dwa generatory i historia audytu. Wartości raportu ewaluacji są stałe — atrapa niczego nie liczy
 * i nie zna progów bramek.
 */
final class FakeDemoData {

    private FakeDemoData() {
    }

    private record Demo(SampleStatus status, String domain, String license, long hoursAgo, String text) {
    }

    private static final List<Demo> HUMAN = List.of(
            new Demo(SampleStatus.VALIDATED, "publicystyka", "CC-BY-4.0", 240,
                    "Rada miasta przegłosowała wczoraj budżet na przyszły rok. Najwięcej pieniędzy trafi na remont "
                            + "szkół i nowe linie tramwajowe, a radni opozycji zapowiadają poprawki."),
            new Demo(SampleStatus.VALIDATED, "blog", "CC-BY-SA-4.0", 230,
                    "W sobotę wreszcie dotarłam na Babią Górę. Mgła zeszła dopiero przy szczycie, ale widok na "
                            + "Tatry wynagrodził wszystkie wcześniejsze narzekania."),
            new Demo(SampleStatus.VALIDATED, "literatura", "domena publiczna", 220,
                    "Wieczór był chłodny, a nad stawem unosiła się mgła. Stary młynarz siedział na progu i liczył "
                            + "gwiazdy, jakby od tego zależał jutrzejszy dzień."),
            new Demo(SampleStatus.VALIDATED, "nauka", "CC-BY-4.0", 210,
                    "W badaniu porównano dwie metody nawadniania upraw. Nawadnianie kropelkowe zmniejszyło zużycie "
                            + "wody o jedną trzecią przy podobnych plonach."),
            new Demo(SampleStatus.VALIDATED, "publicystyka", "CC-BY-4.0", 200,
                    "Kolejarze ostrzegają przed utrudnieniami na trasie do Krakowa. Remont mostu potrwa do końca "
                            + "marca, a część pociągów pojedzie objazdem."),
            new Demo(SampleStatus.VALIDATED, "blog", "CC-BY-4.0", 150,
                    "Mój przepis na pierogi z kaszą i serem dostał od babci order uśmiechu. Sekret? Dużo cebulki "
                            + "i cierpliwość przy wałkowaniu ciasta."),
            new Demo(SampleStatus.VALIDATED, "urzedowe", "domena publiczna", 120,
                    "Wnioski o dofinansowanie należy składać w biurze podawczym do piętnastego dnia miesiąca. "
                            + "Do wniosku dołącza się kosztorys i harmonogram prac."),
            new Demo(SampleStatus.PENDING, "publicystyka", null, 30,
                    "Mieszkańcy osiedla zebrali podpisy pod petycją w sprawie nowego przejścia dla pieszych przy "
                            + "szkole podstawowej."),
            new Demo(SampleStatus.PENDING, "blog", "CC-BY-4.0", 20,
                    "Trzeci dzień deszczu, a kot nadal patrzy na mnie tak, jakbym to ja odpowiadała za pogodę."),
            new Demo(SampleStatus.REJECTED, "nauka", "CC-BY-4.0", 60,
                    "Niniejszy tekst w sposób kompleksowy i wieloaspektowy omawia kluczowe zagadnienia dotyczące "
                            + "innowacyjnych rozwiązań w obszarze zrównoważonego rozwoju."));

    static void load(FakeAdminState state) {
        catalog(state);
        for (var demo : HUMAN) {
            var sample = new FakeSample(state.nextSampleId++, SampleType.HUMAN, demo.text(), state.ago(demo.hoursAgo()));
            sample.status = demo.status();
            sample.domain = demo.domain();
            sample.license = demo.license();
            sample.sourceRef = "demo";
            checks(sample);
            if (demo.status() == SampleStatus.REJECTED) {
                sample.rejection = new Rejection(RejectionReason.LOOKS_AI, "styl typowy dla generatora",
                        FakeAdminState.ACTOR, state.ago(demo.hoursAgo() - 1));
            }
            put(state, sample);
        }
        aiSample(state, "rewrite", "3", "Radni przyjęli wczoraj budżet miasta na kolejny rok. Najwięcej środków "
                + "przeznaczono na modernizację szkół oraz rozbudowę sieci tramwajowej.");
        aiSample(state, "continuation", "2", "Rada miasta przegłosowała wczoraj budżet. Według zapowiedzi pierwsze "
                + "przetargi ruszą już w lutym, a prace potrwają dwa lata.");
        models(state);
        history(state);
    }

    private static void catalog(FakeAdminState state) {
        state.catalog.add(new LlmCatalogEntry(1, "bielik", "11b-v2.3-instruct", "Q4_K_M", 6_720_000_000L,
                "3f5c1d2a9b8e7f6a5d4c3b2a1908f7e6d5c4b3a29180f7e6d5c4b3a291807f6e", "Apache-2.0",
                "c1a9e3f", true, 2));
        state.catalog.add(new LlmCatalogEntry(2, "pllum", "8b-instruct", "Q5_K_M", 5_730_000_000L,
                "9a8b7c6d5e4f30211203f4e5d6c7b8a99a8b7c6d5e4f30211203f4e5d6c7b8a9", "Llama-3.1-Community",
                "7d2b0aa", true, 0));
    }

    private static void checks(FakeSample sample) {
        var manual = switch (sample.status) {
            case VALIDATED -> CheckStatus.PASSED;
            case REJECTED -> CheckStatus.FAILED;
            case PENDING -> CheckStatus.PENDING;
        };
        boolean validated = sample.status != SampleStatus.PENDING;
        sample.tokenCountExact = validated;
        sample.checks.add(new CheckResult(CheckCode.TOKEN_RANGE, validated ? CheckStatus.PASSED : CheckStatus.PENDING,
                CheckSource.AUTO, null));
        sample.checks.add(new CheckResult(CheckCode.LANGUAGE_PL, validated ? CheckStatus.PASSED : CheckStatus.PENDING,
                CheckSource.AUTO, null));
        sample.checks.add(new CheckResult(CheckCode.ENCODING, CheckStatus.PASSED, CheckSource.AUTO, null));
        sample.checks.add(new CheckResult(CheckCode.EXACT_DUPLICATE, CheckStatus.PASSED, CheckSource.AUTO, null));
        sample.checks.add(new CheckResult(CheckCode.LICENSE_DECLARED,
                sample.license == null ? CheckStatus.WARNING : CheckStatus.PASSED, CheckSource.AUTO,
                sample.license == null ? "brak licencji" : null));
        if (sample.type == SampleType.HUMAN) {
            sample.checks.add(new CheckResult(CheckCode.MANUAL_REVIEW, manual, CheckSource.MANUAL, null));
        }
    }

    private static void aiSample(FakeAdminState state, String mode, String templateVersion, String text) {
        var sample = new FakeSample(state.nextSampleId++, SampleType.AI, text, state.ago(100));
        sample.status = SampleStatus.VALIDATED;
        sample.domain = "publicystyka";
        sample.origin = new LineageRow(1, "bielik-11b-v2.3-instruct", mode, templateVersion,
                Map.of("temperature", 0.7, "seed", 1234, "run", 1));
        checks(sample);
        put(state, sample);
    }

    private static void put(FakeAdminState state, FakeSample sample) {
        state.samples.put(sample.id, sample);
        state.sampleByHash.put(sample.textHash, sample.id);
    }

    private static void models(FakeAdminState state) {
        var v1 = new FakeModel("v1", ModelStatus.ARCHIVED, state.ago(60 * 24), null, null);
        v1.championFrom = state.ago(60 * 24);
        v1.championTo = state.ago(20 * 24);
        v1.lambdaVersion = 11;
        // Scenariusz błędu (D1): przywrócenie v1 kończy się FAILED, champion zostaje bez zmian.
        v1.smokeTestFailure = "Test dymny wersji Lambdy 11 nie przeszedł: przekroczony czas rozgrzewania (30 s). "
                + "Alias champion bez zmian.";
        v1.rocAuc = 0.912;
        v1.fprAtAiMin = 0.061;
        var v2 = new FakeModel("v2", ModelStatus.CHAMPION, state.ago(21 * 24), 1L, report("v1", "v2", true));
        v2.championFrom = state.ago(20 * 24);
        v2.lambdaVersion = 14;
        v2.rocAuc = 0.927;
        v2.fprAtAiMin = 0.048;
        state.models.put(v1.version, v1);
        state.models.put(v2.version, v2);

        var run = new FakeRun(state.nextRunId++, new StartRun(1, "rewrite", 3, JobQueue.SPOT),
                "bielik-11b-v2.3-instruct", "rewrite", state.ago(21 * 24 + 2));
        run.status = RunStatus.PROMOTED;
        run.reached = FakeRunPort.STAGES.size() - 1;
        run.version = 1;
        state.runs.put(run.id, run);
    }

    private static void history(FakeAdminState state) {
        state.audit.add(new AuditEntry(state.ago(20 * 24), FakeAdminState.ACTOR, "MODEL_PROMOTED", "model:v2",
                "wersja Lambdy 14"));
        state.audit.add(new AuditEntry(state.ago(59), FakeAdminState.ACTOR, "SAMPLE_REJECTED", "sample:10",
                "LOOKS_AI"));
        state.audit.add(new AuditEntry(state.ago(30), FakeAdminState.ACTOR, "SAMPLE_ADDED", "sample:8", null));
        state.audit.add(new AuditEntry(state.ago(20), FakeAdminState.ACTOR, "SAMPLE_ADDED", "sample:9", null));
    }

    /** Raport champion vs challenger ze stałymi wartościami; {@code promotable} decyduje o wyniku bramek. */
    static EvaluationReport report(String champion, String challenger, boolean promotable) {
        var gates = List.of(
                gate("G1", "ROC-AUC nie gorsze niż championa", "dolna granica 95% CI różnicy ≥ −0,005", 0.927, 0.934,
                        promotable),
                gate("G2", "FPR przy progu AI nie wyższy", "FPR challengera ≤ FPR championa + 0,005", 0.048, 0.041,
                        promotable),
                gate("G3", "Kalibracja", "ECE ≤ 0,05", 0.031, 0.027, true),
                gate("G4", "Przekroje domen", "żadna domena gorsza o więcej niż 0,02", null, null, true),
                gate("G5", "Przekroje generatorów", "żaden generator gorszy o więcej niż 0,02", null, null, true),
                gate("G6", "Zgodny schemat cech", "ta sama wersja feature_schema", null, null, true));
        var bins = List.of(new CalibrationBin(0.0, 0.2, 0.08, 0.07, 160), new CalibrationBin(0.2, 0.4, 0.31, 0.29, 70),
                new CalibrationBin(0.4, 0.6, 0.5, 0.52, 40), new CalibrationBin(0.6, 0.8, 0.7, 0.72, 60),
                new CalibrationBin(0.8, 1.0, 0.92, 0.94, 170));
        var dataset = new DatasetSummary(1240, 620, 620, List.of(new GeneratorShare("bielik-11b-v2.3-instruct", 0.7),
                new GeneratorShare("pllum-8b-instruct", 0.3)), "test-v1", 500,
                "s3://example-bucket/datasets/" + challenger + "/manifest.json");
        return new EvaluationReport(champion, challenger, "test-v1", 500, gates, promotable,
                List.of(new MetricComparison("roc_auc", 0.927, 0.934, 0.007, 0.001, 0.013),
                        new MetricComparison("fpr_at_ai_min", 0.048, 0.041, -0.007, null, null)),
                List.of(new SliceComparison(SliceType.DOMAIN, "publicystyka", 180, 0.93, 0.94, 0.01, true),
                        new SliceComparison(SliceType.DOMAIN, "blog", 120, 0.91, 0.92, 0.01, true),
                        new SliceComparison(SliceType.GENERATOR, "bielik-11b-v2.3-instruct", 350, 0.94, 0.95, 0.01,
                                true)),
                new Calibration(bins, bins, 0.031, 0.027),
                List.of(new ConfusionMatrix(champion == null ? "-" : champion, 0.5, 232, 18, 21, 229),
                        new ConfusionMatrix(challenger, 0.5, 236, 14, 19, 231)),
                List.of(new GlobalImportance("type_token_ratio", "Bogactwo słownictwa", 0.142, 0.151, 1, 1),
                        new GlobalImportance("sentence_length_std", "Zmienność długości zdań", 0.118, 0.109, 2, 2),
                        new GlobalImportance("punctuation_ratio", "Udział interpunkcji", 0.074, 0.081, 3, 3)),
                dataset);
    }

    private static GateResult gate(String code, String label, String rule, Double champion, Double challenger,
                                   boolean passed) {
        Double delta = champion == null || challenger == null ? null : challenger - champion;
        return new GateResult(code, label, rule, champion, challenger, delta, null, null, passed, true, null);
    }
}
