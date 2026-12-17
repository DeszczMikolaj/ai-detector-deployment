package detector.admin.application.port.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import detector.admin.application.port.ConflictException;
import detector.admin.application.port.ValidationException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

/** Asercje błędów portów: 409 z kodem i 422 z polem i kodem. */
final class ContractAssertions {

    private ContractAssertions() {
    }

    static void assertConflict(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ConflictException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    static ValidationException.Violation assertInvalid(ThrowingCallable call, String field, String code) {
        var holder = new ValidationException.Violation[1];
        assertThatThrownBy(call).isInstanceOfSatisfying(ValidationException.class, e -> {
            assertThat(e.violations()).anySatisfy(v -> {
                assertThat(v.field()).isEqualTo(field);
                assertThat(v.code()).isEqualTo(code);
                holder[0] = v;
            });
        });
        return holder[0];
    }
}
