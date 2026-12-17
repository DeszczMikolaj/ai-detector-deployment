package detector.admin.persistence.core;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SampleRepository extends JpaRepository<Sample, Long> {

    /** Id nowej próbki z sekwencji — przed zapisem, żeby próbka ludzka mogła mieć group_id = id. */
    @Query(value = "SELECT nextval(pg_get_serial_sequence('core.sample', 'id'))", nativeQuery = true)
    long nextId();
}
