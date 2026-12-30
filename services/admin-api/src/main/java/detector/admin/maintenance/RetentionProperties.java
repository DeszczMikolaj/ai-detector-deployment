package detector.admin.maintenance;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Retencja logów i zdarzeń ({@code detector.maintenance.retention.*}; etap IV, UC-S2, rys. 25).
 *
 * @param enabled               {@code false} (domyślnie, praca lokalna i testy); na EC2 {@code true}
 * @param cron                  przebieg dzienny w godzinach pracy instancji (ADR-0024); drugi przebieg jest przy
 *                              każdym starcie, więc instancja włączana na krótko też nadrabia zaległości
 * @param zone                  strefa czasowa harmonogramu
 * @param logRetentionDays      retencja {@code obs.inference_log} (D6: 90 dni, całe partycje)
 * @param partitionMonthsAhead  partycje tworzone z wyprzedzeniem
 * @param jobEventRetentionDays retencja {@code ml.job_event} (30 dni)
 */
@ConfigurationProperties("detector.maintenance.retention")
public record RetentionProperties(boolean enabled, String cron, String zone, int logRetentionDays,
                                  int partitionMonthsAhead, int jobEventRetentionDays) {
}
