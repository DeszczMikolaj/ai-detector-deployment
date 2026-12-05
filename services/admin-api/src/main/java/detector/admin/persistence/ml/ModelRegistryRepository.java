package detector.admin.persistence.ml;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModelRegistryRepository extends JpaRepository<ModelRegistry, Long> {

    /** Dla {@link ModelStatus#CHAMPION} najwyżej jeden wynik (indeks model_registry_one_champion). */
    Optional<ModelRegistry> findByStatus(ModelStatus status);

    Optional<ModelRegistry> findByModelVersion(String modelVersion);
}
