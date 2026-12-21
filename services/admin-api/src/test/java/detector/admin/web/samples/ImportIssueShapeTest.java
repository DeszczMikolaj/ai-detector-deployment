package detector.admin.web.samples;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import detector.admin.application.view.ImportReport.ImportIssue;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Oczekiwany kształt {@link ImportIssue} po #114 (R03, R. Rubaszek): {@code (record, field, code, existingSampleId)},
 * {@code field} = pole rekordu albo {@code null} dla rekordu, który nie jest obiektem JSON. Do merge'u #114 test jest
 * pomijany; po scaleniu {@code main} uruchomi się sam i pokaże, czy widok importu (P08) może przejść na komunikaty
 * {@code samples.import.issue.<pole>.<kod>} zamiast ogólnych opisów kodu.
 */
class ImportIssueShapeTest {

    private static List<String> components() {
        return Arrays.stream(ImportIssue.class.getRecordComponents()).map(RecordComponent::getName).toList();
    }

    @Test
    void importIssueNamesTheFieldOfTheRejectedRecord() {
        assumeTrue(components().contains("field"), "ImportIssue bez pola field — czeka na merge #114");

        assertThat(components()).containsExactly("record", "field", "code", "existingSampleId");
        assertThat(Arrays.stream(ImportIssue.class.getRecordComponents()).map(c -> c.getType().getSimpleName()))
                .containsExactly("int", "String", "String", "Long");
    }

    @Test
    void currentShapeIsStillTheOneTheViewUses() {
        assumeTrue(!components().contains("field"), "#114 jest w gałęzi — widok importu do przepięcia na field");

        assertThat(components()).containsExactly("record", "code", "existingSampleId");
    }
}
