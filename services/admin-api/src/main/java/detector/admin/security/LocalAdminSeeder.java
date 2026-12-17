package detector.admin.security;

import java.security.SecureRandom;
import java.sql.Connection;
import java.util.Base64;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Praca lokalna ({@code detector.security.local-admin=true}: profil {@code local} i {@code spring-boot:test-run} z bazą
 * w kontenerze): przy pustej tabeli kont zakłada konto {@code admin} z losowym hasłem i wypisuje je raz w logu. Na EC2
 * właściwość nie jest ustawiona — konta zakłada {@link AccountCommand}.
 */
@Component
@ConditionalOnProperty(name = "detector.security.local-admin", havingValue = "true")
class LocalAdminSeeder implements ApplicationRunner {

    static final String USERNAME = "admin";
    private static final Logger log = LoggerFactory.getLogger(LocalAdminSeeder.class);

    private final DataSource dataSource;
    private final PasswordEncoder encoder;

    LocalAdminSeeder(DataSource dataSource, PasswordEncoder encoder) {
        this.dataSource = dataSource;
        this.encoder = encoder;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            if (AdminAccounts.countUsers(connection) > 0) {
                return;
            }
            byte[] random = new byte[18];
            new SecureRandom().nextBytes(random);
            String password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            AdminAccounts.create(connection, USERNAME, encoder.encode(password));
            log.warn("Profil local: konto {} z hasłem {} (tylko lokalnie; na EC2 konta zakłada polecenie create-user)",
                    USERNAME, password);
        }
    }
}
