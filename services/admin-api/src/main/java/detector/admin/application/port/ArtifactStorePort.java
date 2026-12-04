package detector.admin.application.port;

/**
 * Bucket artefaktów w S3. admin-api zapisuje wyłącznie do {@code runs/} i {@code datasets/} (etap IV, 6.3),
 * a czyta artefakty z dowolnego prefiksu. Klucze są względne wobec bucketa, np. {@code runs/42/manifest.json}.
 */
public interface ArtifactStorePort {

    /**
     * Zapisuje obiekt. W {@code datasets/} tylko jako nowy obiekt (zbiory są niezmienne, „zapis raz”).
     *
     * @throws IllegalArgumentException     klucz poza {@code runs/} i {@code datasets/} albo niepoprawny
     * @throws ArtifactAlreadyExistsException obiekt w {@code datasets/} już istnieje
     * @throws ExternalServiceException     błąd S3
     */
    void write(String key, byte[] content, String contentType);

    /**
     * Odczytuje obiekt.
     *
     * @throws ArtifactNotFoundException obiektu nie ma
     * @throws ExternalServiceException  błąd S3
     */
    byte[] read(String key);

    class ArtifactNotFoundException extends ExternalServiceException {
        public ArtifactNotFoundException(String key) {
            super("Brak artefaktu: " + key);
        }
    }

    class ArtifactAlreadyExistsException extends ExternalServiceException {
        public ArtifactAlreadyExistsException(String key) {
            super("Artefakt już istnieje i nie może być nadpisany: " + key);
        }
    }
}
