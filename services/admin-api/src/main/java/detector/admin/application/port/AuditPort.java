package detector.admin.application.port;

import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.PageOf;
import java.util.Set;

/** Dziennik audytu, od najnowszych wpisów. */
public interface AuditPort {

    /** Dozwolone pola sortowania. */
    Set<String> SORT_FIELDS = Set.of("at");

    /** Strona dziennika; sortowanie spoza {@link #SORT_FIELDS} → {@link ValidationException}. */
    PageOf<AuditEntry> audit(AuditFilter filter, Pageable pageable);
}
