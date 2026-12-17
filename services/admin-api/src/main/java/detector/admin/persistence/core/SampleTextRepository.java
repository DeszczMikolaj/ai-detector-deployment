package detector.admin.persistence.core;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SampleTextRepository extends JpaRepository<SampleText, Long> {

    /** Kontrola duplikatu przed zapisem (rys. 22); hash obejmuje też próbki odrzucone. */
    Optional<SampleText> findByTextSha256(String textSha256);
}
