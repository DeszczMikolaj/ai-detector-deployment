package detector.admin.application.port;

import detector.admin.application.view.LlmCatalogEntry;
import java.util.List;

/** Katalog generatorów — lokalnych LLM (A12). */
public interface CatalogPort {

    List<LlmCatalogEntry> generators();
}
