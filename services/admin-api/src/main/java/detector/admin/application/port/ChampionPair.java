package detector.admin.application.port;

/**
 * Para championa odczytana z aliasu {@code champion} usługi oceny (ADR-0023, pkt 3): wersja Lambdy, obraz i model.
 *
 * @param version     numer wersji Lambdy wskazywanej przez alias
 * @param imageUri    obraz tej wersji
 * @param modelUri    {@code MODEL_URI} tej wersji, np. {@code s3://…/models/v1/}
 * @param modelSha256 {@code MODEL_SHA256} tej wersji albo {@code null}, jeśli wersja go nie ma
 */
public record ChampionPair(String version, String imageUri, String modelUri, String modelSha256) {
}
