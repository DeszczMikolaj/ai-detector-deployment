package detector.admin.security;

import detector.admin.application.audit.CurrentActor;
import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Aktor operacji z kontekstu Spring Security: zalogowany administrator. Bez uwierzytelnienia (konsumenci SQS, zadania
 * okresowe) — system ({@code Optional.empty()}), jak dotąd {@link CurrentActor#SYSTEM}.
 */
@Component
class SecurityCurrentActor implements CurrentActor {

    @Override
    public Optional<Long> userId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AdminPrincipal principal
                ? Optional.of(principal.id())
                : Optional.empty();
    }
}
