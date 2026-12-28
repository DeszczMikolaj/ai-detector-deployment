package detector.admin.web.ui;

import java.util.Locale;
import java.util.Optional;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * Teksty interfejsu z katalogu komunikatów ({@code messages.properties}, UTF-8). Panel jest tylko po polsku; brak klucza
 * kończy się wyjątkiem, więc literówka w szablonie wychodzi w teście, a nie na ekranie.
 */
@Component
public class Texts {

    static final Locale POLISH = Locale.forLanguageTag("pl-PL");

    private final MessageSource messages;

    public Texts(MessageSource messages) {
        this.messages = messages;
    }

    public String get(String key, Object... args) {
        return messages.getMessage(key, args, POLISH);
    }

    /** Tekst dla klucza, który może nie istnieć (np. kod alertu spoza katalogu) — bez wyjątku. */
    public Optional<String> find(String key, Object... args) {
        return Optional.ofNullable(messages.getMessage(key, args, null, POLISH));
    }
}
