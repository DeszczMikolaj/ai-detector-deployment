package detector.admin.security;

import java.io.Serial;
import org.springframework.security.core.AuthenticationException;

/** Para (login, IP) jest zablokowana po nieudanych próbach — strona logowania pokazuje {@code ?locked}. */
public class LoginLockedException extends AuthenticationException {

    @Serial
    private static final long serialVersionUID = 1L;

    public LoginLockedException() {
        super("Zbyt wiele nieudanych prób logowania");
    }
}
