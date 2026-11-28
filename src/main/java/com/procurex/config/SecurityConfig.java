
package com.procurex.config;

import com.procurex.security.JwtService;
import com.procurex.security.RestAccessDeniedHandler;
import com.procurex.security.RestAuthenticationEntryPoint;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final RestAuthenticationEntryPoint authenticationEntryPoint;
    private final RestAccessDeniedHandler accessDeniedHandler;

    public SecurityConfig(
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler) {
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CorsConfigurationSource corsConfigurationSource)
            throws Exception {

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .csrf(csrf -> csrf.disable())

                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))

                .authorizeHttpRequests(auth -> auth

                        // Allow CORS preflight requests
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // Authentication
                        .requestMatchers(
                                "/api/auth/register",
                                "/api/auth/login"
                        ).permitAll()

                        // Tender permissions
                        .requestMatchers(HttpMethod.GET, "/api/tenders/**")
                        .authenticated()

                        .requestMatchers(HttpMethod.POST, "/api/tenders/**")
                        .hasRole("OFFICER")

                        .requestMatchers(HttpMethod.PUT, "/api/tenders/**")
                        .hasRole("OFFICER")

                        .requestMatchers(HttpMethod.DELETE, "/api/tenders/**")
                        .hasRole("OFFICER")

                        // Officer-only dashboard aggregates contain cross-bidder totals.
                        .requestMatchers(HttpMethod.GET, "/api/dashboard/officer")
                        .hasRole("OFFICER")

                        // Bid permissions
                        // Only officers can view all bids for a tender
                        .requestMatchers(HttpMethod.GET, "/api/bids/tender/**")
                        .hasRole("OFFICER")

                        // Bidders can view their own bids
                        .requestMatchers(HttpMethod.GET, "/api/bids/my")
                        .authenticated()

                        .requestMatchers(HttpMethod.GET, "/api/bids/**")
                        .authenticated()

                        .requestMatchers(HttpMethod.POST, "/api/bids/**")
                        .hasRole("BIDDER")

                        // Only officers can accept or reject bids
                        .requestMatchers(HttpMethod.PUT, "/api/bids/*/decision")
                        .hasRole("OFFICER")

                        // Bidder routes are limited by role here and by ownership in BidService.
                        .requestMatchers(HttpMethod.PUT, "/api/bids/**")
                        .hasRole("BIDDER")

                        .requestMatchers(HttpMethod.DELETE, "/api/bids/**")
                        .hasRole("BIDDER")

                        .anyRequest().authenticated()
                )

                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                        .jwt(jwt -> jwt
                                .jwtAuthenticationConverter(jwtAuthenticationConverter())
                        )
                );

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") String configuredOrigins) {

        if (configuredOrigins == null || configuredOrigins.isBlank()) {
            throw new IllegalStateException(
                    "CORS_ALLOWED_ORIGINS must contain at least one allowed origin.");
        }

        List<String> allowedOrigins = Arrays.stream(configuredOrigins.split(",", -1))
                .map(String::trim)
                .toList();

        if (allowedOrigins.stream().anyMatch(String::isEmpty)) {
            throw new IllegalStateException(
                    "CORS_ALLOWED_ORIGINS contains an empty origin entry.");
        }

        for (String origin : allowedOrigins) {
            URI uri;
            try {
                uri = URI.create(origin);
            } catch (IllegalArgumentException exception) {
                throw new IllegalStateException(
                        "CORS_ALLOWED_ORIGINS must contain valid HTTP(S) origins only.");
            }

            if (origin.contains("*") ||
                    !("http".equalsIgnoreCase(uri.getScheme()) ||
                            "https".equalsIgnoreCase(uri.getScheme())) ||
                    uri.getHost() == null ||
                    uri.getRawUserInfo() != null ||
                    uri.getRawPath() != null && !uri.getRawPath().isEmpty() ||
                    uri.getRawQuery() != null ||
                    uri.getRawFragment() != null) {
                throw new IllegalStateException(
                        "CORS_ALLOWED_ORIGINS must contain exact HTTP(S) origins without paths or wildcards.");
            }
        }

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);

        configuration.setAllowedMethods(List.of(
                "GET",
                "POST",
                "PUT",
                "PATCH",
                "DELETE",
                "OPTIONS"
        ));

        configuration.setAllowedHeaders(List.of("*"));

        configuration.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", configuration);

        return source;
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {

        JwtGrantedAuthoritiesConverter authoritiesConverter =
                new JwtGrantedAuthoritiesConverter();

        authoritiesConverter.setAuthoritiesClaimName("role");
        authoritiesConverter.setAuthorityPrefix("");

        JwtAuthenticationConverter converter =
                new JwtAuthenticationConverter();

        converter.setJwtGrantedAuthoritiesConverter(authoritiesConverter);

        return converter;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public JwtDecoder jwtDecoder(JwtService jwtService) {

        return NimbusJwtDecoder
                .withSecretKey(jwtService.getSecretKey())
                .macAlgorithm(MacAlgorithm.HS512)
                .build();
    }
}
