package detector.admin.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

/**
 * Logowanie formularzem z blokadą dla pary (login, IP) — WF-A-01, U-07.
 *
 * <ul>
 *   <li>zablokowana para: hasło nie jest w ogóle sprawdzane ({@link LoginLockedException}),</li>
 *   <li>każda nieudana próba — złe hasło, nieistniejący login, konto wyłączone — zwiększa licznik i daje ten sam
 *       komunikat, więc odpowiedź nie zdradza, które konta istnieją,</li>
 *   <li>login dłuższy niż {@link AdminAccounts#MAX_USERNAME} i hasło dłuższe niż {@link AdminAccounts#MAX_PASSWORD}
 *       są odrzucane przed Argon2 (kosztowne haszowanie bardzo długiego hasła to prosty atak DoS).</li>
 * </ul>
 * Logi zawierają login i adres, nigdy hasła.
 */
class LockingAuthenticationProvider implements AuthenticationProvider {

    private static final Logger log = LoggerFactory.getLogger(LockingAuthenticationProvider.class);
    static final String UNKNOWN_IP = "0.0.0.0";

    private final AuthenticationProvider delegate;
    private final LoginAttempts attempts;
    private final AdminUserDetailsService users;

    LockingAuthenticationProvider(AuthenticationProvider delegate, LoginAttempts attempts,
                                  AdminUserDetailsService users) {
        this.delegate = delegate;
        this.attempts = attempts;
        this.users = users;
    }

    @Override
    public Authentication authenticate(Authentication authentication) {
        String username = authentication.getName() == null ? "" : authentication.getName().strip();
        String ip = authentication.getDetails() instanceof WebAuthenticationDetails details
                && details.getRemoteAddress() != null ? details.getRemoteAddress() : UNKNOWN_IP;
        if (username.length() > AdminAccounts.MAX_USERNAME) {
            log.atInfo().addKeyValue("event", "admin_login_failed").addKeyValue("ip", ip)
                    .log("Odrzucone logowanie: zbyt długi login");
            throw new BadCredentialsException("Nieprawidłowy login lub hasło");
        }
        if (attempts.isLocked(username, ip)) {
            log.atWarn().addKeyValue("event", "admin_login_locked").addKeyValue("username", username)
                    .addKeyValue("ip", ip).log("Logowanie zablokowane dla pary (login, IP)");
            throw new LoginLockedException();
        }
        Object credentials = authentication.getCredentials();
        if (credentials == null || credentials.toString().length() > AdminAccounts.MAX_PASSWORD) {
            return fail(username, ip, new BadCredentialsException("Nieprawidłowy login lub hasło"));
        }
        Authentication result;
        try {
            result = delegate.authenticate(new UsernamePasswordAuthenticationToken(username, credentials));
        } catch (AuthenticationException e) {
            return fail(username, ip, e);
        }
        attempts.reset(username, ip);
        if (result != null && result.getPrincipal() instanceof AdminPrincipal principal) {
            users.recordLogin(principal.id());
        }
        log.atInfo().addKeyValue("event", "admin_login_succeeded").addKeyValue("username", username)
                .addKeyValue("ip", ip).log("Zalogowano administratora");
        return result;
    }

    private Authentication fail(String username, String ip, AuthenticationException cause) {
        attempts.recordFailure(username, ip);
        log.atInfo().addKeyValue("event", "admin_login_failed").addKeyValue("username", username)
                .addKeyValue("ip", ip).addKeyValue("reason", cause.getClass().getSimpleName())
                .log("Nieudane logowanie");
        // Konto wyłączone i nieistniejące dają ten sam wyjątek co złe hasło.
        throw new BadCredentialsException("Nieprawidłowy login lub hasło", cause);
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
