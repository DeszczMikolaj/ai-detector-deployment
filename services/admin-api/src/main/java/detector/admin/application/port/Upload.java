package detector.admin.application.port;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * Plik próbek do importu — bez typów Spring Web ({@code MultipartFile}), żeby porty od nich nie zależały.
 * Limit rozmiaru sprawdza konstruktor; limit liczby rekordów — port po odczycie ({@value #MAX_RECORDS}).
 *
 * @param filename    nazwa pliku z formularza (tylko do raportu, nie do ścieżek)
 * @param contentType typ MIME z formularza
 * @param sizeBytes   rozmiar w bajtach, 1–{@value #MAX_BYTES}
 * @param content     źródło treści otwierane przez port
 */
public record Upload(String filename, String contentType, long sizeBytes, Content content) {

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    public static final int MAX_RECORDS = 1000;

    public Upload {
        Objects.requireNonNull(content, "content");
        if (filename == null || filename.isBlank()) {
            throw ValidationException.of("file", "REQUIRED");
        }
        if (sizeBytes < 1) {
            throw ValidationException.of("file", "EMPTY");
        }
        if (sizeBytes > MAX_BYTES) {
            throw ValidationException.of("file", "TOO_LARGE");
        }
    }

    /** Treść pliku; każde {@link #open()} zwraca nowy strumień, który zamyka wywołujący. */
    @FunctionalInterface
    public interface Content {
        InputStream open() throws IOException;
    }
}
