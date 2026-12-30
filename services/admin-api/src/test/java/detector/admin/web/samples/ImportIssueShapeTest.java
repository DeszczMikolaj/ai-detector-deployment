package detector.admin.web.samples;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.view.ImportReport.ImportIssue;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Kształt {@link ImportIssue} (#114, R03): widok importu pokazuje pole rekordu i link do istniejącej próbki, więc zmiana
 * nazwy albo kolejności składowych musi być świadoma.
 */
class ImportIssueShapeTest {

    private static List<String> components() {
        return Arrays.stream(ImportIssue.class.getRecordComponents()).map(RecordComponent::getName).toList();
    }

    @Test
    void importIssueNamesTheFieldOfTheRejectedRecord() {
        assertThat(components()).containsExactly("record", "field", "code", "existingSampleId");
        assertThat(Arrays.stream(ImportIssue.class.getRecordComponents()).map(c -> c.getType().getSimpleName()))
                .containsExactly("int", "String", "String", "Long");
    }
}
