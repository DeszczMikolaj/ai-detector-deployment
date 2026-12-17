package detector.admin;

import org.springframework.boot.SpringApplication;

/**
 * Uruchomienie lokalne bez instalowania PostgreSQL: {@code ./mvnw spring-boot:test-run} startuje aplikację
 * z bazą w kontenerze (wymaga Dockera). Przy pustej bazie powstaje konto {@code admin} z losowym hasłem w logu
 * ({@code LocalAdminSeeder}).
 */
public class TestAdminApiApplication {

    public static void main(String[] args) {
        String[] withLocalAdmin = java.util.Arrays.copyOf(args, args.length + 1);
        withLocalAdmin[args.length] = "--detector.security.local-admin=true";
        SpringApplication.from(AdminApiApplication::main)
                .with(PostgresContainerConfiguration.class)
                .run(withLocalAdmin);
    }
}
