package detector.admin.application.view;

import java.util.List;
import java.util.Objects;

/**
 * Formularz nowego uruchomienia (A5): warunki startu, generatory, szablony promptów, szacunek kosztu i czasu oraz
 * klucz idempotencji (UUID) wstawiany do ukrytego pola formularza.
 */
public record NewRunForm(List<Precondition> preconditions, List<LlmCatalogEntry> generators,
                         List<PromptTemplateOption> templates, int samplesToUse, int chunkSize, String estimate,
                         String idempotencyKey) {

    public NewRunForm {
        preconditions = List.copyOf(preconditions);
        generators = List.copyOf(generators);
        templates = List.copyOf(templates);
        Objects.requireNonNull(idempotencyKey, "idempotencyKey");
    }

    /** {@code true}, gdy spełniono wszystkie warunki startu. */
    public boolean canStart() {
        return preconditions.stream().allMatch(Precondition::met);
    }
}
