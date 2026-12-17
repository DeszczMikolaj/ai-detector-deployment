package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;

import detector.admin.application.view.ModelRow;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Wersje modeli w atrapach w formacie rejestru R02 ({@code v2}, {@code v1.1}), lista od najnowszego. */
class FakeVersionFormatTest {

    private static final Pattern REGISTRY = Pattern.compile("^v[1-9][0-9]*(\\.[1-9][0-9]*)?$");

    @Test
    void nextVersionTakesTheNextMajorNumber() {
        assertThat(FakeRunPort.nextVersion(Set.of())).isEqualTo("v1");
        assertThat(FakeRunPort.nextVersion(Set.of("v1", "v2"))).isEqualTo("v3");
        assertThat(FakeRunPort.nextVersion(Set.of("v1.1", "v2", "v10"))).isEqualTo("v11");
    }

    @Test
    void demoModelsUseTheRegistryFormatAndListNewestFirst() {
        var state = FakeAdminState.demo(2);
        List<ModelRow> rows = new FakeModelPort(state).list();

        assertThat(rows).extracting(ModelRow::version).containsExactly("v2", "v1");
        assertThat(rows).extracting(ModelRow::version).allMatch(v -> REGISTRY.matcher(v).matches());
    }
}
