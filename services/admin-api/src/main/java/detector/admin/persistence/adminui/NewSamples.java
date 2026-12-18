package detector.admin.persistence.adminui;

/**
 * Definicja „nowej próbki” dla progu N i wejścia uruchomienia (etap IV, podrozdz. 7.8, pod tab. 30): zweryfikowana
 * próbka ludzka spoza snapshotu treningowego zarejestrowanego modelu i spoza rezerwy testowej (ADR-0020). Przegląd
 * i start uruchomienia liczą próbki tym samym warunkiem.
 */
final class NewSamples {

    /** Warunek {@code WHERE} na aliasie {@code s} tabeli {@code core.sample}. */
    static final String CONDITION = """
            s.label = 'human' AND s.status = 'validated'
              AND NOT EXISTS (SELECT 1 FROM ml.dataset_snapshot_member m
                              JOIN ml.model_registry r ON r.train_snapshot_id = m.snapshot_id
                              WHERE m.sample_id = s.id)
              AND s.split_bucket NOT BETWEEN 10 AND 14""";

    private NewSamples() {
    }
}
