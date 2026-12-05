package detector.admin.persistence.ml;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PipelineJobRepository extends JpaRepository<PipelineJob, String> {
}
