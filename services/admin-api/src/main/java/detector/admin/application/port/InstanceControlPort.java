package detector.admin.application.port;

/** Sterowanie instancją EC2, na której działa admin-api (U-29, ADR-0024). */
public interface InstanceControlPort {

    /**
     * Zleca zatrzymanie własnej instancji. Wywołanie wraca od razu; system wyłącza się zwykłą ścieżką
     * (usługa {@code admin} → {@code docker compose down}, łagodne zamknięcie aplikacji i bazy).
     *
     * @throws ExternalServiceException gdy AWS jest niedostępny, wyłączony albo nie znamy identyfikatora instancji
     */
    void stopSelf();
}
