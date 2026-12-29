package detector.admin.web.error;

import java.util.List;

/**
 * Błąd do wyświetlenia: status, tytuł i opis z katalogu komunikatów, lista naruszeń (422) i identyfikator żądania do
 * zgłoszenia. Nigdy treść wyjątku 5xx ani dane z żądania.
 */
public record ErrorView(int status, String title, String message, List<String> details, String requestId) {

    public ErrorView {
        details = List.copyOf(details);
    }
}
