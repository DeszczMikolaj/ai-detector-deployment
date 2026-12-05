package detector.admin.persistence.core;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SampleCheckRepository extends JpaRepository<SampleCheck, SampleCheckId> {
}
