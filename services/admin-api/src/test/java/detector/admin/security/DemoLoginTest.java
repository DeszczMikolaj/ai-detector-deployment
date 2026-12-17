package detector.admin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

/** Logowanie w profilu demo: losowe hasło z logu, jedno konto, blokada prób jak w bazie. */
@ExtendWith(OutputCaptureExtension.class)
class DemoLoginTest {

    private static final String IP = "127.0.0.1";

    @Test
    void passwordFromTheLogOpensTheOnlyAccount(CapturedOutput output) {
        var encoder = AdminAccounts.passwordEncoder();

        var users = new DemoLogin().demoUsers(encoder);

        var logged = Pattern.compile("konto admin z hasłem (\\S+) ").matcher(output.getAll());
        assertThat(logged.find()).isTrue();
        var admin = users.loadUserByUsername("Admin");
        assertThat(encoder.matches(logged.group(1), admin.getPassword())).isTrue();
        assertThat(logged.group(1)).hasSizeGreaterThanOrEqualTo(AdminAccounts.MIN_PASSWORD);

        // Po zalogowaniu hash znika z sesji; następne logowanie nadal działa.
        admin.eraseCredentials();
        users.recordLogin(admin.id());
        assertThat(users.loadUserByUsername("admin").getPassword()).isNotNull();
        assertThatThrownBy(() -> users.loadUserByUsername("ktos")).isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void fifthFailureLocksOnlyThatLoginAndAddress() {
        var attempts = new DemoLogin().demoLoginAttempts();
        for (int i = 1; i < LoginAttempts.MAX_FAILURES; i++) {
            attempts.recordFailure("admin", IP);
        }
        assertThat(attempts.isLocked("admin", IP)).isFalse();

        attempts.recordFailure("ADMIN", IP);

        assertThat(attempts.isLocked("admin", IP)).isTrue();
        assertThat(attempts.isLocked("admin", "127.0.0.2")).isFalse();
        attempts.reset("admin", IP);
        assertThat(attempts.isLocked("admin", IP)).isFalse();
    }
}
