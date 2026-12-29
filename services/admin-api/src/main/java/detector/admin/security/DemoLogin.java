package detector.admin.security;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Logowanie w profilu {@code demo} (bez bazy): jedno konto {@code admin} z losowym hasłem wypisanym w logu, jak w
 * {@link LocalAdminSeeder}. Łańcuch zabezpieczeń ({@link SecurityConfiguration}) zostaje bez zmian — w pamięci są tylko
 * konta i licznik nieudanych prób, bo ich realizacje czytają {@code core.app_user} i {@code core.login_attempt}.
 * Beany bazodanowe usuwa {@code DemoConfiguration}. {@code demo} działa wyłącznie z profilem {@code fake}.
 */
@Configuration(proxyBeanMethods = false)
@Profile("demo & fake")
class DemoLogin {

    static final String USERNAME = "admin";
    private static final Logger log = LoggerFactory.getLogger(DemoLogin.class);

    @Bean
    AdminUserDetailsService demoUsers(PasswordEncoder encoder) {
        byte[] random = new byte[18];
        new SecureRandom().nextBytes(random);
        String password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        log.warn("Profil demo: konto {} z hasłem {} (tylko lokalnie, nowe przy każdym starcie)", USERNAME, password);
        return new InMemoryUsers(encoder.encode(password));
    }

    @Bean
    LoginAttempts demoLoginAttempts() {
        return new InMemoryAttempts();
    }

    /** Jedno konto; {@link AdminPrincipal} powstaje przy każdym logowaniu, bo po nim hash jest z niego usuwany. */
    static final class InMemoryUsers extends AdminUserDetailsService {

        private final String passwordHash;

        InMemoryUsers(String passwordHash) {
            super(null);
            this.passwordHash = passwordHash;
        }

        @Override
        public AdminPrincipal loadUserByUsername(String username) {
            if (!USERNAME.equalsIgnoreCase(username)) {
                throw new UsernameNotFoundException("Brak konta");
            }
            return new AdminPrincipal(1, USERNAME, passwordHash, true);
        }

        @Override
        public void recordLogin(long userId) {
            // Bez bazy nie ma kolumny last_login_at.
        }
    }

    /** Te same limity co w bazie: {@link LoginAttempts#MAX_FAILURES} w oknie blokuje parę (login, IP). */
    static final class InMemoryAttempts extends LoginAttempts {

        private record Counter(int failures, Instant windowStart, Instant lockedUntil) {
        }

        private final Map<String, Counter> counters = new HashMap<>();

        InMemoryAttempts() {
            super(null);
        }

        private static String key(String username, String ip) {
            return username.toLowerCase(Locale.ROOT) + '|' + ip;
        }

        @Override
        public synchronized boolean isLocked(String username, String ip) {
            var counter = counters.get(key(username, ip));
            return counter != null && counter.lockedUntil() != null && counter.lockedUntil().isAfter(Instant.now());
        }

        @Override
        public synchronized void recordFailure(String username, String ip) {
            var now = Instant.now();
            counters.values().removeIf(c -> c.windowStart().isBefore(now.minus(RETENTION)));
            counters.compute(key(username, ip), (k, old) -> {
                boolean fresh = old == null || old.windowStart().isBefore(now.minus(WINDOW));
                int failures = fresh ? 1 : old.failures() + 1;
                return new Counter(failures, fresh ? now : old.windowStart(),
                        failures >= MAX_FAILURES ? now.plus(LOCK) : null);
            });
        }

        @Override
        public synchronized void reset(String username, String ip) {
            counters.remove(key(username, ip));
        }
    }
}
