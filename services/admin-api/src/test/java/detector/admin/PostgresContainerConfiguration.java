package detector.admin;

import java.nio.file.Path;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * PostgreSQL w kontenerze dla testów i uruchomienia lokalnego. Ten sam obraz co na EC2 (ADR-0024, etap IV 7.12:
 * testy repozytoriów i migracji na Testcontainers z {@code postgres:16}) i ten sam skrypt ról co w
 * {@code docker-compose.yml} ({@code db/init/01-roles.sh}), więc testy działają na prawdziwych uprawnieniach:
 * aplikacja łączy się jako {@code tai_app}, a Flyway jako {@code tai_migrator} (etap IV, tab. 29).
 *
 * <p>Hasła poniżej dotyczą wyłącznie efemerycznego kontenera testowego.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainerConfiguration {

    public static final String POSTGRES_IMAGE = "postgres:16";
    public static final String APP_USER = "tai_app";
    public static final String APP_PASSWORD = "test-app";
    public static final String MIGRATOR_USER = "tai_migrator";
    public static final String MIGRATOR_PASSWORD = "test-migrator";
    public static final String READONLY_USER = "tai_readonly";
    public static final String READONLY_PASSWORD = "test-readonly";

    private static final Path ROLES_SCRIPT = Path.of("db", "init", "01-roles.sh");

    @Bean
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(POSTGRES_IMAGE)
                .withCopyFileToContainer(MountableFile.forHostPath(ROLES_SCRIPT, 0755),
                        "/docker-entrypoint-initdb.d/01-roles.sh")
                .withEnv("TAI_MIGRATOR_PASSWORD", MIGRATOR_PASSWORD)
                .withEnv("TAI_APP_PASSWORD", APP_PASSWORD)
                .withEnv("TAI_READONLY_PASSWORD", READONLY_PASSWORD);
    }

    /** Bez {@code @ServiceConnection}: ta łączyłaby się jako superużytkownik kontenera, z pominięciem ról. */
    @Bean
    DynamicPropertyRegistrar postgresProperties(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", () -> APP_USER);
            registry.add("spring.datasource.password", () -> APP_PASSWORD);
            registry.add("spring.flyway.user", () -> MIGRATOR_USER);
            registry.add("spring.flyway.password", () -> MIGRATOR_PASSWORD);
        };
    }
}
