package detector.admin.persistence.ml;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LlmCatalogRepository extends JpaRepository<LlmCatalog, Short> {
}
