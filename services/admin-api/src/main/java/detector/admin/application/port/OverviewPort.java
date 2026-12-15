package detector.admin.application.port;

import detector.admin.application.view.OverviewView;
import java.util.Optional;

/** Przegląd (A2). */
public interface OverviewPort {

    /** Przegląd, jeśli zmienił się od {@code sinceVersion}; {@code Optional.empty()} → 204. */
    Optional<OverviewView> overview(long sinceVersion);
}
