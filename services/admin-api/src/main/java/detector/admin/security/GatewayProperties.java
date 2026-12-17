package detector.admin.security;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Brama Cloudflare przed panelem (ADR-0027 pkt 3c, #46): {@code enabled} — admin-api przyjmuje tylko żądania z nagłówkiem
 * {@code X-Gateway-Verify}; {@code secrets} — jedna albo dwie wartości (rotacja). Na EC2 ustawia je Compose z SSM
 * ({@code prepare.sh}); lokalnie i w testach brama jest wyłączona.
 */
@ConfigurationProperties(prefix = "detector.security.gateway")
public record GatewayProperties(boolean enabled, List<String> secrets) {

    public GatewayProperties {
        secrets = secrets == null ? List.of()
                : secrets.stream().map(String::strip).filter(secret -> !secret.isEmpty()).toList();
        if (enabled && (secrets.isEmpty() || secrets.size() > 2)) {
            throw new IllegalStateException("detector.security.gateway.secrets: przy włączonej bramie 1 albo 2 wartości, jest "
                    + secrets.size());
        }
    }
}
