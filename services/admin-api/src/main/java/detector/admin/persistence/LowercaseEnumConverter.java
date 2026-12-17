package detector.admin.persistence;

import jakarta.persistence.AttributeConverter;
import java.util.Locale;

/**
 * Wyliczenia zapisywane w bazie małymi literami, jak w modelu danych etapu IV (rys. 17–19, zapytania z podrozdz.
 * 7.10, kontrakty R01): {@code HUMAN ↔ 'human'}, {@code ADMIN_UPLOAD ↔ 'admin_upload'}. Wyliczenia zgodne z
 * rekordami widoków panelu (np. {@code RunStatus}) mają w bazie wielkie litery i używają {@code @Enumerated(STRING)}.
 */
public abstract class LowercaseEnumConverter<E extends Enum<E>> implements AttributeConverter<E, String> {

    private final Class<E> type;

    protected LowercaseEnumConverter(Class<E> type) {
        this.type = type;
    }

    @Override
    public String convertToDatabaseColumn(E value) {
        return value == null ? null : value.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public E convertToEntityAttribute(String value) {
        return value == null ? null : Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
    }
}
