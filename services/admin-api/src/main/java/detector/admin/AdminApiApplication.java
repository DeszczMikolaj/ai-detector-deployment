package detector.admin;

import detector.admin.security.AccountCommand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * admin-api — panel administratora i backend ścieżki administracyjnej (ADR-0011).
 *
 * <p>Układ pakietów (etap IV, tab. 16; specyfikacja P03 w {@code docs/design/frontend/porty-i-widoki.md}):
 * <ul>
 *   <li>{@code detector.admin.web} — kontrolery, obsługa htmx i błędów (admin-ui, P. Stangret),</li>
 *   <li>{@code detector.admin.application.port} / {@code .view} / {@code .fake} — porty, rekordy widoków, atrapy,</li>
 *   <li>{@code detector.admin.security} — Spring Security (M08),</li>
 *   <li>{@code detector.admin.aws} — klienci AWS SDK i procedura wydania (M02, ADR-0023),</li>
 *   <li>{@code detector.admin.persistence}, {@code .pipeline}, {@code .events}, {@code .maintenance} — dane i douczanie
 *       (R. Rubaszek).</li>
 * </ul>
 * Kierunek zależności: {@code web → application ← (persistence, aws, pipeline)}. Warstwa {@code web} nie używa encji
 * JPA ani klientów AWS (ADR-0022).
 */
@SpringBootApplication
public class AdminApiApplication {

    public static void main(String[] args) {
        // create-user / set-password: polecenie zakładania kont (WF-A-02) zamiast startu aplikacji.
        if (AccountCommand.handles(args)) {
            System.exit(AccountCommand.main(args));
        }
        SpringApplication.run(AdminApiApplication.class, args);
    }
}
