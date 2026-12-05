package detector.admin.persistence.core;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    /** Login bez rozróżniania wielkości liter, zgodnie z indeksem unikalnym na lower(username). */
    @Query("SELECT u FROM AppUser u WHERE lower(u.username) = lower(:username)")
    Optional<AppUser> findByUsernameIgnoreCase(@Param("username") String username);
}
