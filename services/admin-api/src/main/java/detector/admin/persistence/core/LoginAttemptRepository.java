package detector.admin.persistence.core;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, LoginAttemptId> {
}
