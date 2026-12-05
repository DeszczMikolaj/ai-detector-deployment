package detector.admin.persistence.core;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.net.InetAddress;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Klucz złożony: para (login małymi literami, adres IP). */
@Embeddable
public record LoginAttemptId(
        @Column(name = "username_lower")
        String usernameLower,
        @JdbcTypeCode(SqlTypes.INET)
        @Column(name = "ip")
        InetAddress ip) implements Serializable {
}
