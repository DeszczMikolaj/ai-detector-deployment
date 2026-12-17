package detector.admin.application.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Reguła ticku atrap ({@code detector.fake.run-tick-every}, domyślnie 2, zakres 1–10). */
class FakeTickRuleTest {

    @Test
    void defaultTickAdvancesEverySecondCall() {
        var state = FakeAdminState.demo(2);

        assertThat(IntStream.rangeClosed(1, 6).filter(state::shouldAdvance)).containsExactly(2, 4, 6);
        assertThat(state.shouldAdvance(0)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 10})
    void tickIsConfigurable(int every) {
        var state = FakeAdminState.demo(every);

        assertThat(state.runTickEvery()).isEqualTo(every);
        assertThat(IntStream.rangeClosed(1, 30).filter(state::shouldAdvance).count()).isEqualTo(30 / every);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 11, -1})
    void tickOutsideRangeIsRejected(int every) {
        assertThatIllegalArgumentException().isThrownBy(() -> new FakeProperties(every))
                .withMessageContaining("detector.fake.run-tick-every");
        assertThatIllegalArgumentException().isThrownBy(() -> FakeAdminState.demo(every));
    }

    @Test
    void runStatusShowsBothNoChangeAndProgressWithDefaultTick() {
        var state = FakeAdminState.demo(2);
        var runs = new FakeRunPort(state);
        long id = runs.start(FakeScenarioTest.command(runs), java.util.UUID.randomUUID());

        long v0 = runs.status(id, 0).orElseThrow().version();      // 1. odczyt: stan bez zmian etapu
        var second = runs.status(id, v0);                          // 2. odczyt: tick → nowy etap
        var third = runs.status(id, second.orElseThrow().version()); // 3. odczyt: brak zmian → 204

        assertThat(second.get().status()).isEqualTo(detector.admin.application.view.RunStatus.VALIDATING);
        assertThat(third).isEmpty();
    }
}
