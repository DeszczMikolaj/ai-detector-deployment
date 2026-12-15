package detector.admin.application.view;

/** Generator (lokalny LLM) z katalogu (A12): wersja, kwantyzacja, suma kontrolna, licencja, rewizja HF. */
public record LlmCatalogEntry(long id, String family, String version, String quantization, long sizeBytes,
                              String sha256, String license, String hfRevision, boolean active,
                              long samplesGenerated) {
}
