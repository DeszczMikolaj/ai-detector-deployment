package detector.admin.application.port;

import java.util.Optional;

/**
 * Czy trwa operacja, której nie wolno przerwać zatrzymaniem instancji panelu: uruchomienie douczania albo promocja
 * lub rollback modelu (U-29). Implementację na bazie dostarcza moduł pipeline (R05, R. Rubaszek).
 */
public interface PipelineActivityPort {

    /** @return opis trwającej operacji (do logu) albo pusty, gdy nic nie trwa */
    Optional<String> activeOperation();
}
