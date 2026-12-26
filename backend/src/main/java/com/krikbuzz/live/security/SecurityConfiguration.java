package com.krikbuzz.live.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.io.IOException;
import java.util.Map;

@Configuration
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain filterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtFilter,
            ObjectMapper mapper
    ) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) ->
                                writeError(response, mapper, 401, "Unauthorized",
                                        "Authentication required"))
                        .accessDeniedHandler((request, response, exception) ->
                                writeError(response, mapper, 403, "Forbidden",
                                        "Insufficient role")))
                .authorizeHttpRequests(auth -> auth
                        // Frontend files and public endpoints
                        .requestMatchers(
                                "/",
                                "/index.html",
                                "/assets/**",
                                "/icon.svg",
                                "/manifest.webmanifest",
                                "/sw.js",
                                "/favicon.ico",
                                "/api/health",
                                "/api/auth/**",
                                "/api/matches",
                                "/api/matches/*/balls",
                                "/api/push/public-key",
                                "/ws/**"
                        ).permitAll()

                        // Public read-only match endpoints
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/matches/*",
                                "/api/matches/*/leaderboard",
                                "/api/matches/*/chat",
                                "/api/matches/*/summaries"
                        ).permitAll()

                        // Ask is public; the service applies its scope and grounding checks
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/matches/*/ask"
                        ).permitAll()

                        // Only admins may manually simulate deliveries
                        .requestMatchers("/api/matches/*/simulate").hasRole("ADMIN")

                        // Other endpoints require a valid bearer token
                        .anyRequest().authenticated())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static void writeError(
            HttpServletResponse response,
            ObjectMapper mapper,
            int status,
            String error,
            String message
    ) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), Map.of(
                "status", status,
                "error", error,
                "message", message
        ));
    }
}