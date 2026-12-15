package detector.admin.application.fake;

import detector.admin.application.port.AuditFilter;
import detector.admin.application.port.AuditPort;
import detector.admin.application.port.Pageable;
import detector.admin.application.view.AuditEntry;
import detector.admin.application.view.PageOf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Atrapa {@link AuditPort}. Przy równych znacznikach czasu nowszy jest wpis dodany później. */
final class FakeAuditPort implements AuditPort {

    private final FakeAdminState state;

    FakeAuditPort(FakeAdminState state) {
        this.state = state;
    }

    @Override
    public PageOf<AuditEntry> audit(AuditFilter filter, Pageable pageable) {
        pageable.requireSortIn(SORT_FIELDS);
        synchronized (state) {
            List<AuditEntry> matching = new ArrayList<>(state.audit.stream()
                    .filter(e -> filter.actor() == null || filter.actor().equals(e.actor()))
                    .filter(e -> filter.action() == null || filter.action().equals(e.action()))
                    .filter(e -> filter.from() == null
                            || !e.at().atZoneSameInstant(FakeAdminState.ZONE).toLocalDate().isBefore(filter.from()))
                    .filter(e -> filter.to() == null
                            || !e.at().atZoneSameInstant(FakeAdminState.ZONE).toLocalDate().isAfter(filter.to()))
                    .toList());
            matching.sort(Comparator.comparing(AuditEntry::at)); // stabilne: kolejność dodania przy remisie
            if (pageable.descending()) {
                Collections.reverse(matching);
            }
            var items = matching.stream().skip(pageable.offset()).limit(pageable.size()).toList();
            return new PageOf<>(items, pageable.page(), pageable.size(), matching.size(), pageable.sort());
        }
    }
}
