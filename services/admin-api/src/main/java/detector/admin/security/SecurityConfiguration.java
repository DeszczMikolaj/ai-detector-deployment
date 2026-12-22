package detector.admin.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;

/**
 * Bezpieczeństwo panelu (M08; etap IV 6.3, ADR-0011, ADR-0027 pkt 3a; WF-A-01, U-07).
 *
 * <ul>
 *   <li>logowanie formularzem: {@code POST /login} z {@code username}, {@code password} i tokenem CSRF; przekierowania
 *       {@code ?error}, {@code ?locked}, {@code ?logout}, {@code ?expired} (kontrakt z admin-ui, #85),</li>
 *   <li>bez logowania tylko strona logowania, zasoby statyczne i status {@code /actuator/health} (deploy),</li>
 *   <li>CSRF: token w sesji, w formularzach jako pole, w żądaniach htmx jako nagłówek z meta tagu,</li>
 *   <li>sesja 30 min, ciasteczko {@code HttpOnly; Secure; SameSite=Strict} — {@code server.servlet.session}
 *       w {@code application.yaml},</li>
 *   <li>nagłówki bezpieczeństwa wyłącznie z {@code SecurityHeadersFilter} — domyślne nagłówki Spring Security są
 *       wyłączone, żeby nie było duplikatów (#85).</li>
 * </ul>
 * Przed łańcuchem Spring Security działa {@link GatewayVerifyFilter} (sekret bramy, #46): po poprawnym sekrecie adres
 * do blokady pochodzi z {@code X-Forwarded-For} ustawionego przez bramę, a przy wyłączonej bramie — z połączenia.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableConfigurationProperties(GatewayProperties.class)
public class SecurityConfiguration {

    static final String SESSION_COOKIE = "JSESSIONID";
    static final String[] PUBLIC_PATHS = {"/login", "/assets/**", "/actuator/health", "/actuator/health/**", "/error"};

    @Bean
    PasswordEncoder passwordEncoder() {
        return AdminAccounts.passwordEncoder();
    }

    @Bean
    SecurityFilterChain adminSecurity(HttpSecurity http, AdminUserDetailsService users, LoginAttempts attempts,
                                      PasswordEncoder passwordEncoder) throws Exception {
        var passwords = new DaoAuthenticationProvider(users);
        passwords.setPasswordEncoder(passwordEncoder);
        var sessions = new HtmxAwareSessionHandling();
        // Po zalogowaniu wracamy pod adres strony, nie fragmentu htmx ani zasobu.
        var requestCache = new HttpSessionRequestCache();
        requestCache.setRequestMatcher(request ->
                "GET".equals(request.getMethod()) && !HtmxAwareSessionHandling.isHtmx(request));

        // Jawny menedżer BEZ rodzica: odrzucenie przez LockingAuthenticationProvider (np. blokada) nie może przejść do
        // globalnego menedżera z beana UserDetailsService, który sprawdziłby samo hasło i ominął blokadę.
        var authentication = new ProviderManager(new LockingAuthenticationProvider(passwords, attempts, users));

        http.authenticationManager(authentication)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(PUBLIC_PATHS).permitAll()
                        .anyRequest().hasRole(AdminPrincipal.ROLE))
                .formLogin(form -> form
                        .loginPage("/login")
                        .failureHandler((request, response, exception) -> response.sendRedirect(
                                request.getContextPath() + (exception instanceof LoginLockedException
                                        ? "/login?locked" : "/login?error")))
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .deleteCookies(SESSION_COOKIE)
                        .permitAll())
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(sessions))
                .sessionManagement(session -> session.invalidSessionStrategy(sessions))
                .requestCache(cache -> cache.requestCache(requestCache))
                .headers(headers -> headers.disable());
        return http.build();
    }
}
