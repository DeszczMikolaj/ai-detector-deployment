package detector.admin.persistence.ml;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PipelineStepRepository extends JpaRepository<PipelineStep, PipelineStepId> {
}
