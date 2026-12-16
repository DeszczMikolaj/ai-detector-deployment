package detector.admin.web.runs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.port.JobQueue;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

/** Polecenie startu z pól formularza: generator, szablon {@code id:wersja}, kolejka, potwierdzenie on-demand. */
class StartRunCommandTest {

    @Test
    void validFieldsBecomeACommand() {
        var spot = RunsController.command("1", "rewrite:3", "SPOT", null);
        assertThat(spot.generatorId()).isEqualTo(1);
        assertThat(spot.templateId()).isEqualTo("rewrite");
        assertThat(spot.templateVersion()).isEqualTo(3);
        assertThat(spot.queue()).isEqualTo(JobQueue.SPOT);

        assertThat(RunsController.command(" 2 ", "continue:2", "ondemand", "true").queue())
                .isEqualTo(JobQueue.ONDEMAND);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "NULL|rewrite:3|SPOT|NULL|generatorId:REQUIRED",
            "abc|rewrite:3|SPOT|NULL|generatorId:REQUIRED",
            "1|NULL|SPOT|NULL|template:REQUIRED",
            "1|rewrite|SPOT|NULL|template:REQUIRED",
            "1|:3|SPOT|NULL|template:REQUIRED",
            "1|rewrite:x|SPOT|NULL|template:REQUIRED",
            "1|rewrite:0|SPOT|NULL|templateVersion:OUT_OF_RANGE",
            "1|rewrite:3|NULL|NULL|queue:REQUIRED",
            "1|rewrite:3|GPU|NULL|queue:REQUIRED",
            "1|rewrite:3|ONDEMAND|NULL|confirmOnDemand:REQUIRED",
            "1|rewrite:3|ONDEMAND|on|confirmOnDemand:REQUIRED"})
    void invalidFieldsNameTheField(String generator, String template, String queue, String confirm,
                                   String violation) {
        assertThatThrownBy(() -> RunsController.command(generator, template, queue, confirm))
                .hasMessage(violation);
    }
}
