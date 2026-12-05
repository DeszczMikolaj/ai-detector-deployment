package detector.admin.persistence.ml;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PipelineRunInputRepository extends JpaRepository<PipelineRunInput, PipelineRunInputId> {
}
