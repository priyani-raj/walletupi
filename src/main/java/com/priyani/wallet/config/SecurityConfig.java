package com.priyani.wallet.config;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.priyani.wallet.security.LoginRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;

/**
 * Stateless JWT security: no sessions, no cookies, so no CSRF surface.
 * Public: registration, login, and the static UI. Everything else under /api needs a valid Bearer token.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // The UI is a same-origin single-page app with no inline scripts or styles, so a strict policy works.
    // It stops injected scripts from loading or sending data anywhere else.
    private static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self'",
            "img-src 'self' data:",
            "connect-src 'self'",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .headers(headers -> {
                    headers.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY));
                    headers.referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER));
                    headers.addHeaderWriter(new StaticHeadersWriter("Permissions-Policy",
                            "camera=(), microphone=(), geolocation=()"));
                    // Spring Security already adds X-Content-Type-Options, X-Frame-Options, Cache-Control
                    // and (over HTTPS only) Strict-Transport-Security.
                })
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/users").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .oauth2ResourceServer(oauth -> oauth.jwt(Customizer.withDefaults()));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecretKey jwtSecretKey(@Value("${app.jwt.secret:}") String secret) {
        if (secret.isBlank()) {
            // Safe by default: no secret configured means a random one per start (tokens stop working on restart).
            // Nobody can forge tokens because there is no published default to guess.
            byte[] random = new byte[32];
            new java.security.SecureRandom().nextBytes(random);
            org.slf4j.LoggerFactory.getLogger(SecurityConfig.class).warn(
                    "JWT_SECRET is not set: using a random key for this run. Set JWT_SECRET for any real deployment.");
            return new SecretKeySpec(random, "HmacSHA256");
        }
        if (secret.toLowerCase(java.util.Locale.ROOT).contains("change-me")) {
            throw new IllegalStateException("app.jwt.secret is still a placeholder: set a real random value");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret must be at least 32 characters (256 bits) for HS256");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSecretKey) {
        // Verifies the signature and the expiry on every request.
        return NimbusJwtDecoder.withSecretKey(jwtSecretKey).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    LoginRateLimiter loginRateLimiter(
            @Value("${app.security.login.max-failures-per-email}") int perEmail,
            @Value("${app.security.login.max-failures-per-ip}") int perIp,
            @Value("${app.security.login.window-minutes}") long windowMinutes) {
        return new LoginRateLimiter(perEmail, perIp, Duration.ofMinutes(windowMinutes), Clock.systemUTC());
    }
}
