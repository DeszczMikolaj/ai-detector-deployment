package detector.admin.persistence.adminui;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Odczyt ustawień liczbowych z {@code core.app_setting} (wartości domyślne z migracji V8). Brak klucza to błąd
 * konfiguracji bazy, a nie powód do cichej wartości domyślnej.
 */
@Component
public class Settings {

    static final String TOKEN_MIN = "validate.token_min";
    static final String TOKEN_MAX = "validate.token_max";
    static final String MIN_NEW_SAMPLES = "retrain.min_new_samples";
    static final String RUNNABLE_MAX_MINUTES = "batch.runnable_max_minutes";
    static final String GENERATE_CHUNK_SIZE = "generate.chunk_size";

    private final JdbcTemplate jdbc;

    public Settings(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public int integer(String key) {
        List<String> values = jdbc.queryForList("SELECT value::text FROM core.app_setting WHERE key = ?",
                String.class, key);
        if (values.isEmpty()) {
            throw new IllegalStateException("brak ustawienia " + key + " w core.app_setting");
        }
        return Integer.parseInt(values.getFirst().replace("\"", "").strip());
    }
}
