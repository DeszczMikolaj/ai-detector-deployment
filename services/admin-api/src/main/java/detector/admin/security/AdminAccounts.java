package detector.admin.security;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.regex.Pattern;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Zakładanie kont administratorów i zmiana hasła — poleceniem na serwerze, bez rejestracji w panelu (WF-A-02). Wspólne
 * dla {@link AccountCommand} i konta lokalnego ({@link LocalAdminSeeder}). Działa na zwykłym połączeniu JDBC, bez
 * kontekstu Springa, więc polecenie nie uruchamia aplikacji (schedulerów, konsumentów, wieczornego zatrzymania EC2).
 */
public final class AdminAccounts {

    public static final int MAX_USERNAME = 64;
    public static final int MIN_PASSWORD = 12;
    public static final int MAX_PASSWORD = 256;
    static final Pattern USERNAME = Pattern.compile("[a-z0-9][a-z0-9._-]{2," + (MAX_USERNAME - 1) + "}");
    static final String UNIQUE_VIOLATION = "23505";

    private AdminAccounts() {
    }

    /**
     * Argon2id z parametrami zalecanymi przez OWASP (Password Storage Cheat Sheet): 19 MiB pamięci, 2 iteracje,
     * 1 wątek; sól 16 B, skrót 32 B.
     */
    public static PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 19 * 1024, 2);
    }

    /** @throws IllegalArgumentException login albo hasło niezgodne z zasadami (komunikat dla administratora) */
    static void validate(String username, char[] password) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            throw new IllegalArgumentException("Login: 3–" + MAX_USERNAME
                    + " znaków, małe litery łacińskie, cyfry, kropka, myślnik lub podkreślenie; na początku litera lub cyfra.");
        }
        if (password == null || password.length < MIN_PASSWORD || password.length > MAX_PASSWORD) {
            throw new IllegalArgumentException("Hasło: od " + MIN_PASSWORD + " do " + MAX_PASSWORD + " znaków.");
        }
    }

    /** Zakłada konto i dopisuje wpis do dziennika audytu (aktor: system). Zwraca {@code core.app_user.id}. */
    static long create(Connection connection, String username, String passwordHash) throws SQLException {
        return inTransaction(connection, () -> {
            long id;
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO core.app_user (username, password_hash, password_changed_at) VALUES (?, ?, now()) RETURNING id")) {
                insert.setString(1, username);
                insert.setString(2, passwordHash);
                id = single(insert);
            } catch (SQLException e) {
                if (UNIQUE_VIOLATION.equals(e.getSQLState())) {
                    throw new IllegalArgumentException("Konto " + username + " już istnieje.", e);
                }
                throw e;
            }
            audit(connection, "ADMIN_USER_CREATED", id, username);
            return id;
        });
    }

    /** Ustawia nowe hasło istniejącego konta i dopisuje wpis do dziennika audytu. Zwraca {@code core.app_user.id}. */
    static long setPassword(Connection connection, String username, String passwordHash) throws SQLException {
        return inTransaction(connection, () -> {
            long id;
            try (PreparedStatement update = connection.prepareStatement(
                    "UPDATE core.app_user SET password_hash = ?, password_changed_at = now() WHERE lower(username) = lower(?) RETURNING id")) {
                update.setString(1, passwordHash);
                update.setString(2, username);
                try (ResultSet rs = update.executeQuery()) {
                    if (!rs.next()) {
                        throw new IllegalArgumentException("Konto " + username + " nie istnieje.");
                    }
                    id = rs.getLong(1);
                }
            }
            audit(connection, "ADMIN_PASSWORD_SET", id, username);
            return id;
        });
    }

    static long countUsers(Connection connection) throws SQLException {
        try (PreparedStatement count = connection.prepareStatement("SELECT count(*) FROM core.app_user")) {
            return single(count);
        }
    }

    private static void audit(Connection connection, String action, long id, String username) throws SQLException {
        try (PreparedStatement audit = connection.prepareStatement(
                "INSERT INTO core.audit_log (action, target_type, target_id, details) VALUES (?, 'app_user', ?, jsonb_build_object('username', ?::text))")) {
            audit.setString(1, action);
            audit.setString(2, Long.toString(id));
            audit.setString(3, username);
            audit.executeUpdate();
        }
    }

    private static long single(PreparedStatement statement) throws SQLException {
        try (ResultSet rs = statement.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @FunctionalInterface
    private interface SqlWork {
        long run() throws SQLException;
    }

    private static long inTransaction(Connection connection, SqlWork work) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);
        try {
            long result = work.run();
            connection.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }
}
