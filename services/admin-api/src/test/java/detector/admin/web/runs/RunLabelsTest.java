package detector.admin.web.runs;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.view.BatchState;
import detector.admin.application.view.JobKind;
import detector.admin.application.view.RunStatus;
import detector.admin.application.view.StepState;
import detector.admin.web.ui.LayoutContext;
import detector.admin.web.ui.Texts;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

/**
 * Każdy stan maszyny stanów uruchomienia (R05: te same wartości {@link RunStatus}) i etapu ma etykietę w katalogu;
 * stan bez etykiety pokazuje swój kod zamiast przerywać stronę.
 */
class RunLabelsTest {

    @Test
    void everyRunAndStepStateHasALabelAndASymbol() throws IOException {
        var messages = new Properties();
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/messages.properties"),
                StandardCharsets.UTF_8)) {
            messages.load(in);
        }
        for (RunStatus status : RunStatus.values()) {
            assertThat(messages.getProperty("run.status." + status.name())).as(status.name()).isNotBlank();
        }
        for (StepState state : StepState.values()) {
            assertThat(messages.getProperty("runs.step." + state.name())).as(state.name()).isNotBlank();
            assertThat(messages.getProperty("runs.step.symbol." + state.name())).as(state.name()).isNotBlank();
        }
        for (BatchState state : BatchState.values()) {
            assertThat(messages.getProperty("runs.jobs.state." + state.name())).as(state.name()).isNotBlank();
            assertThat(messages.getProperty("runs.jobs.symbol." + state.name())).as(state.name()).isNotBlank();
        }
        for (JobKind kind : JobKind.values()) {
            assertThat(messages.getProperty("runs.jobs.kind." + kind.name())).as(kind.name()).isNotBlank();
        }
    }

    @Test
    void stateWithoutALabelShowsItsCode() {
        var source = new StaticMessageSource();
        source.addMessage("run.status.QUEUED", Locale.forLanguageTag("pl-PL"), "W kolejce");
        var layout = new LayoutContext(new Texts(source), "DEV", Optional.empty(), List.of(), null);

        assertThat(layout.stateLabel("run.status.", "QUEUED")).isEqualTo("W kolejce");
        assertThat(layout.stateLabel("run.status.", "RETRYING")).isEqualTo("RETRYING");
    }
}
