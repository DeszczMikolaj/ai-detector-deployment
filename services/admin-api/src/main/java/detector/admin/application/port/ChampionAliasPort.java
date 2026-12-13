package detector.admin.application.port;

/** Odczyt aliasu {@code champion} usługi oceny — źródła prawdy o championie (zasada P7, ADR-0023). */
public interface ChampionAliasPort {

    /** @throws ExternalServiceException gdy AWS jest niedostępny albo wyłączony */
    ChampionPair readChampion();
}
