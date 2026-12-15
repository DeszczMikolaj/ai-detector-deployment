package detector.admin.application.audit;

import java.util.Optional;

/**
 * Kto wykonuje operację: {@code created_by}, {@code reviewed_by} i {@code audit_log.actor_user_id}. Do czasu Spring
 * Security (M08) działa {@link #SYSTEM}; M08 dostarczy realizację z kontekstu bezpieczeństwa jako bean typu
 * {@code CurrentActor}, bez zmian w serwisach.
 */
public interface CurrentActor {

    /** Operacja bez zalogowanego użytkownika: kolumny aktora są {@code null}, dziennik pokazuje „system”. */
    CurrentActor SYSTEM = Optional::empty;

    /** Nazwa aktora systemowego w widokach dziennika audytu. */
    String SYSTEM_NAME = "system";

    /** {@code core.app_user.id} zalogowanego administratora albo {@code Optional.empty()} dla systemu. */
    Optional<Long> userId();
}
