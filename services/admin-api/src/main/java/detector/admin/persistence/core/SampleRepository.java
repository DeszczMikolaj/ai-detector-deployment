package detector.admin.persistence.core;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SampleRepository extends JpaRepository<Sample, Long> {

    /** Id nowej próbki z sekwencji — przed zapisem, żeby próbka ludzka mogła mieć group_id = id. */
    @Query(value = "SELECT nextval(pg_get_serial_sequence('core.sample', 'id'))", nativeQuery = true)
    long nextId();

    /** Próbka z blokadą wiersza ({@code SELECT … FOR UPDATE}): dwie równoległe decyzje nie nadpiszą się nawzajem. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Sample s WHERE s.id = :id")
    Optional<Sample> lockById(@Param("id") long id);
}
