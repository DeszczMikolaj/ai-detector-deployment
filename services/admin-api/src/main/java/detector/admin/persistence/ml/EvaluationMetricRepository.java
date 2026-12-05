package detector.admin.persistence.ml;

import org.springframework.data.jpa.repository.JpaRepository;

public interface EvaluationMetricRepository extends JpaRepository<EvaluationMetric, Long> {
}
