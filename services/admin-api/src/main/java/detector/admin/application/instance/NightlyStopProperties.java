package detector.admin.application.instance;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Wieczorne zatrzymanie instancji panelu ({@code detector.maintenance.nightly-stop.*}, U-29).
 *
 * @param enabled   {@code false} (domyślnie, praca lokalna i testy); na EC2 {@code true}
 * @param cron      kiedy próbować (domyślnie co 30 min od 20:00 do 01:30; o 02:00 zatrzymuje EventBridge Scheduler)
 * @param zone      strefa czasowa harmonogramu
 * @param minUptime nie zatrzymuj instancji uruchomionej przed chwilą — administrator, który włączył panel wieczorem,
 *                  ma czas na pracę (bezpiecznik o 02:00 działa niezależnie)
 */
@ConfigurationProperties("detector.maintenance.nightly-stop")
public record NightlyStopProperties(boolean enabled, String cron, String zone, Duration minUptime) {
}
