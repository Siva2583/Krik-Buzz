package com.krikbuzz.live.config;
import com.krikbuzz.live.user.*;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;

@Configuration
@EnableConfigurationProperties({JwtProperties.class, AdminProperties.class, SimulatorProperties.class})
public class AppConfiguration {
    @Bean PasswordEncoder passwordEncoder(){ return new BCryptPasswordEncoder(); }
    @Bean ApplicationRunner seedAdmin(AdminProperties p, UserRepository users, PasswordEncoder encoder) {
        return args -> {
            if (!StringUtils.hasText(p.getEmail()) && !StringUtils.hasText(p.getPassword())) return;
            if (!StringUtils.hasText(p.getEmail()) || !StringUtils.hasText(p.getPassword()))
                throw new IllegalStateException("ADMIN_EMAIL and ADMIN_PASSWORD must both be configured");
            String email=p.getEmail().trim().toLowerCase();
            users.findByEmailIgnoreCase(email).ifPresentOrElse(existing -> {
                if (existing.getRole()!=Role.ADMIN) throw new IllegalStateException("Configured admin email belongs to a non-admin account");
            }, () -> users.save(new AppUser(email, encoder.encode(p.getPassword()), p.getName(), Role.ADMIN)));
        };
    }
}
