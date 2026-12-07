package com.azurenas.azure_nas_manager;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

import java.util.UUID;

/**
 * Cadena de seguridad exclusiva para /actuator/**.
 * - /actuator/health e /info son públicos (los usa Render y UptimeRobot).
 * - El resto (métricas, prometheus) exige usuario técnico por HTTP Basic.
 * Si MONITOR_PASSWORD no está definida, se genera una clave aleatoria y las
 * métricas quedan bloqueadas (más seguro que dejarlas abiertas).
 */
@Configuration
public class ActuatorSecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain actuatorChain(HttpSecurity http,
            @Value("${monitor.user:monitor}") String user,
            @Value("${monitor.password:}") String password) throws Exception {
        String clave = password.isBlank() ? UUID.randomUUID().toString() : password;
        UserDetails monitor = User.withUsername(user)
                .password(new BCryptPasswordEncoder().encode(clave))
                .roles("MONITOR").build();
        http.securityMatcher("/actuator/**")
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                .anyRequest().hasRole("MONITOR"))
            .httpBasic(Customizer.withDefaults())
            .csrf(c -> c.disable())
            .userDetailsService(new InMemoryUserDetailsManager(monitor));
        return http.build();
    }
}
