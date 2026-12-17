package detector.admin.persistence.obs;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DriftWeeklySummaryRepository extends JpaRepository<DriftWeeklySummary, DriftWeeklySummaryId> {
}
