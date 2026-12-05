package detector.admin.application.instance;

import detector.admin.application.port.PipelineActivityPort;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Atrapa {@link PipelineActivityPort} do czasu R05: uruchomień i promocji jeszcze nie ma, więc nic nie trwa.
 * Do usunięcia, gdy moduł pipeline dostarczy adapter na bazie (stany uruchomienia i {@code model_promotion}).
 */
@Component
public class NoPipelineActivity implements PipelineActivityPort {

    @Override
    public Optional<String> activeOperation() {
        return Optional.empty();
    }
}
