package detector.admin.security;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Polecenie zakładania kont na serwerze (WF-A-02), uruchamiane zamiast aplikacji:
 * <pre>
 * docker compose run --rm --no-deps api create-user &lt;login&gt;
 * docker compose run --rm --no-deps api set-password &lt;login&gt;
 * </pre>
 * Hasło jest czytane z konsoli dwa razy (bez echa), nigdy z argumentów — te widać w historii powłoki i w {@code ps}.
 * Bez terminala (np. {@code docker compose run -T}) dwie linie ze standardowego wejścia. Połączenie z bazą z tych samych
 * zmiennych co aplikacja ({@code DB_URL}, {@code DB_USER}, {@code DB_PASSWORD}).
 *
 * <p>Kody wyjścia: 0 — gotowe, 1 — błąd danych lub bazy, 2 — złe wywołanie.
 */
public final class AccountCommand {

    static final String CREATE = "create-user";
    static final String SET_PASSWORD = "set-password";
    static final Set<String> COMMANDS = Set.of(CREATE, SET_PASSWORD);

    @FunctionalInterface
    interface PasswordReader {
        char[] read(String prompt) throws IOException;
    }

    @FunctionalInterface
    interface ConnectionFactory {
        Connection open() throws SQLException;
    }

    private AccountCommand() {
    }

    public static boolean handles(String[] args) {
        return args != null && args.length > 0 && COMMANDS.contains(args[0]);
    }

    /** Punkt wejścia z {@code AdminApiApplication.main}. */
    public static int main(String[] args) {
        Map<String, String> env = System.getenv();
        ConnectionFactory db = () -> DriverManager.getConnection(
                env.getOrDefault("DB_URL", "jdbc:postgresql://localhost:5432/detector"),
                env.getOrDefault("DB_USER", "tai_app"), env.getOrDefault("DB_PASSWORD", ""));
        return run(args, passwordReader(), db, AdminAccounts.passwordEncoder(), System.out, System.err);
    }

    static int run(String[] args, PasswordReader passwords, ConnectionFactory db, PasswordEncoder encoder,
                   PrintStream out, PrintStream err) {
        if (!handles(args) || args.length != 2) {
            err.println("Użycie: create-user <login> | set-password <login>");
            return 2;
        }
        String command = args[0];
        String username = args[1].strip().toLowerCase(java.util.Locale.ROOT);
        char[] password = null;
        char[] repeated = null;
        try {
            password = passwords.read("Hasło dla " + username + ": ");
            repeated = passwords.read("Powtórz hasło: ");
            if (password == null || !Arrays.equals(password, repeated)) {
                err.println("Hasła się różnią.");
                return 1;
            }
            AdminAccounts.validate(username, password);
            String hash = encoder.encode(new String(password));
            try (Connection connection = db.open()) {
                long id = CREATE.equals(command)
                        ? AdminAccounts.create(connection, username, hash)
                        : AdminAccounts.setPassword(connection, username, hash);
                out.println((CREATE.equals(command) ? "Założono konto " : "Ustawiono hasło konta ") + username
                        + " (id " + id + ").");
                return 0;
            }
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            return 1;
        } catch (IOException | SQLException e) {
            err.println("Błąd: " + e.getMessage());
            return 1;
        } finally {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
            if (repeated != null) {
                Arrays.fill(repeated, '\0');
            }
        }
    }

    private static PasswordReader passwordReader() {
        Console console = System.console();
        if (console != null) {
            return console::readPassword;
        }
        BufferedReader stdin = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        return prompt -> {
            String line = stdin.readLine();
            return line == null ? null : line.toCharArray();
        };
    }
}
