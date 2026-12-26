package com.krikbuzz.live.security;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import java.util.Map;

@Configuration
public class SecurityConfiguration {
    @Bean SecurityFilterChain filterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter, ObjectMapper mapper) throws Exception {
        return http.csrf(csrf->csrf.disable()).httpBasic(b->b.disable()).formLogin(f->f.disable())
                .sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->writeError(res,mapper,401,"Unauthorized","Authentication required"))
                        .accessDeniedHandler((req,res,ex)->writeError(res,mapper,403,"Forbidden","Insufficient role")))

                        .authorizeHttpRequests(a->a.requestMatchers(
                                        "/", "/index.html", "/assets/**", "/icon.svg",
                                        "/manifest.webmanifest", "/sw.js", "/favicon.ico",
                                        "/api/health", "/api/auth/**", "/api/matches",
                                        "/api/matches/*/balls", "/api/push/public-key", "/ws/**"
                                ).permitAll()
                        .requestMatchers("/api/matches/*/simulate").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class).build();
    }
    private static void writeError(HttpServletResponse r,ObjectMapper m,int status,String error,String message) throws java.io.IOException {
        r.setStatus(status);r.setContentType(MediaType.APPLICATION_JSON_VALUE);m.writeValue(r.getOutputStream(),Map.of("status",status,"error",error,"message",message));
    }
}
