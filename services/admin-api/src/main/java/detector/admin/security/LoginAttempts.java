package detector.admin.security;

import java.time.Duration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Blokada po nieudanych logowaniach dla pary (login, adres IP) w {@code core.login_attempt} (WF-A-01, U-07): 5 prób
 * w ciągu 15 minut blokuje parę na 15 minut. Licznik działa także dla nieistniejących loginów, więc blokada nie zdradza,
 * które konta istnieją, a atakujący z innego adresu nie zablokuje administratora. Stan jest w bazie, więc przetrwa
 * restart. Czas liczy baza ({@code now()}), a licznik zmienia jedno polecenie {@code INSERT … ON CONFLICT}, więc
 * równoległe próby się nie gubią.
 */
@Component
public class LoginAttempts {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);
    static final Duration LOCK = Duration.ofMinutes(15);
    /** Wiersze bez aktywnej blokady starsze niż doba są usuwane przy kolejnej nieudanej próbie. */
    static final Duration RETENTION = Duration.ofDays(1);

    private final JdbcClient jdbc;

    public LoginAttempts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isLocked(String username, String ip) {
        Long locked = jdbc.sql("""
                        SELECT count(*) FROM core.login_attempt
                        WHERE username_lower = lower(:username) AND ip = CAST(:ip AS inet) AND locked_until > now()
                        """)
                .param("username", username)
                .param("ip", ip)
                .query(Long.class)
                .single();
        return locked > 0;
    }

    /** Liczy nieudaną próbę; okno starsze niż {@link #WINDOW} zaczyna się od nowa. */
    public void recordFailure(String username, String ip) {
        jdbc.sql("""
                        INSERT INTO core.login_attempt AS a (username_lower, ip, failed_count, window_start, locked_until)
                        VALUES (lower(:username), CAST(:ip AS inet), 1, now(),
                                CASE WHEN 1 >= :max THEN now() + :lockSeconds * interval '1 second' END)
                        ON CONFLICT (username_lower, ip) DO UPDATE SET
                            failed_count = CASE WHEN a.window_start < now() - :windowSeconds * interval '1 second'
                                                THEN 1 ELSE a.failed_count + 1 END,
                            window_start = CASE WHEN a.window_start < now() - :windowSeconds * interval '1 second'
                                                THEN now() ELSE a.window_start END,
                            locked_until = CASE WHEN (CASE WHEN a.window_start < now() - :windowSeconds * interval '1 second'
                                                           THEN 1 ELSE a.failed_count + 1 END) >= :max
                                                THEN now() + :lockSeconds * interval '1 second'
                                                ELSE a.locked_until END
                        """)
                .param("username", username)
                .param("ip", ip)
                .param("max", MAX_FAILURES)
                .param("windowSeconds", WINDOW.toSeconds())
                .param("lockSeconds", LOCK.toSeconds())
                .update();
        jdbc.sql("""
                        DELETE FROM core.login_attempt
                        WHERE window_start < now() - :retentionSeconds * interval '1 second'
                          AND (locked_until IS NULL OR locked_until < now())
                        """)
                .param("retentionSeconds", RETENTION.toSeconds())
                .update();
    }

    /** Udane logowanie czyści licznik pary. */
    public void reset(String username, String ip) {
        jdbc.sql("DELETE FROM core.login_attempt WHERE username_lower = lower(:username) AND ip = CAST(:ip AS inet)")
                .param("username", username)
                .param("ip", ip)
                .update();
    }
}
