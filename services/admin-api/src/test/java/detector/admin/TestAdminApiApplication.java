package detector.admin;

import org.springframework.boot.SpringApplication;

/**
 * Uruchomienie lokalne bez instalowania PostgreSQL: {@code ./mvnw spring-boot:test-run} startuje aplikację
 * z bazą w kontenerze (wymaga Dockera).
 */
public class TestAdminApiApplication {

    public static void main(String[] args) {
        SpringApplication.from(AdminApiApplication::main)
                .with(PostgresContainerConfiguration.class)
                .run(args);
    }
}
