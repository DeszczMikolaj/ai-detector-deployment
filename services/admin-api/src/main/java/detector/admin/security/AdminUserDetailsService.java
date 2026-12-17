package detector.admin.security;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;

/** Konta z {@code core.app_user}; login bez rozróżniania wielkości liter (indeks {@code lower(username)}). */
@Component
public class AdminUserDetailsService implements UserDetailsService {

    private final JdbcClient jdbc;

    public AdminUserDetailsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public AdminPrincipal loadUserByUsername(String username) {
        return jdbc.sql("""
                        SELECT id, username, password_hash, enabled
                        FROM core.app_user
                        WHERE lower(username) = lower(:username)
                        """)
                .param("username", username)
                .query((rs, row) -> new AdminPrincipal(rs.getLong("id"), rs.getString("username"),
                        rs.getString("password_hash"), rs.getBoolean("enabled")))
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Brak konta"));
    }

    /** Data ostatniego logowania (kolumna informacyjna). */
    public void recordLogin(long userId) {
        jdbc.sql("UPDATE core.app_user SET last_login_at = now() WHERE id = :id").param("id", userId).update();
    }
}
