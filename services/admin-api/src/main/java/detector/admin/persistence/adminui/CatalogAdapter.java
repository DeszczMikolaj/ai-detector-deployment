package detector.admin.persistence.adminui;

import detector.admin.application.port.CatalogPort;
import detector.admin.application.view.LlmCatalogEntry;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * {@link CatalogPort} na {@code ml.llm_catalog} (P09, A12): generatory z sumą kontrolną, licencją i rewizją HF oraz
 * liczbą wygenerowanych próbek ({@code core.sample_lineage}). Kolejność stała: rodzina, wersja, kwantyzacja.
 */
@Component
@Profile("!fake")
public class CatalogAdapter implements CatalogPort {

    private final NamedParameterJdbcTemplate jdbc;

    public CatalogAdapter(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<LlmCatalogEntry> generators() {
        return jdbc.query("""
                SELECT c.id, c.family, c.version, c.quantization, c.size_bytes, c.sha256, c.license, c.hf_revision,
                       c.active, (SELECT count(*) FROM core.sample_lineage l WHERE l.generator_id = c.id) AS generated
                FROM ml.llm_catalog c
                ORDER BY c.family, c.version, c.quantization""", Map.of(), (rs, i) -> new LlmCatalogEntry(
                rs.getLong("id"), rs.getString("family"), rs.getString("version"), rs.getString("quantization"),
                rs.getLong("size_bytes"), rs.getString("sha256").strip(), rs.getString("license"),
                rs.getString("hf_revision"), rs.getBoolean("active"), rs.getLong("generated")));
    }
}
