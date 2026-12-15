package detector.admin.application.view;

/** Szablon promptu do wyboru w formularzu nowego uruchomienia. */
public record PromptTemplateOption(String id, int version, String mode, String label, String paramsSummary) {
}
