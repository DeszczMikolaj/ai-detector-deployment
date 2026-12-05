package detector.admin.persistence;

import detector.admin.application.port.ChampionStatePort;
import detector.admin.persistence.ml.ModelRegistryRepository;
import detector.admin.persistence.ml.ModelStatus;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Champion zapisany w rejestrze modeli ({@code ml.model_registry}, status {@code champion}) do porównania z aliasem
 * Lambdy przy starcie (zasada P7). Wersja to numer wersji Lambdy, na którą wskazywał alias przy ostatniej promocji
 * lub rollbacku, a model — prefiks artefaktu {@code models/vN/} (jak {@code MODEL_URI}).
 */
@Component
public class ChampionStateAdapter implements ChampionStatePort {

    private final ModelRegistryRepository models;

    public ChampionStateAdapter(ModelRegistryRepository models) {
        this.models = models;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecordedChampion> recordedChampion() {
        return models.findByStatus(ModelStatus.CHAMPION)
                .map(m -> new RecordedChampion(String.valueOf(m.getLambdaVersion()), m.getArtifactS3Uri()));
    }
}
