package com.simulation.simulation_backend.config;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        http
            .csrf(csrf -> csrf.disable())
            .formLogin(form -> form.disable())
            .httpBasic(basic -> basic.disable())
            .sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )
            
            .exceptionHandling(exception -> exception
                .authenticationEntryPoint((request, response, authException) ->
                    response.sendError(
                        HttpServletResponse.SC_UNAUTHORIZED,
                        "Unauthorized"
                    )
                )
                .accessDeniedHandler((request, response, accessDeniedException) ->
                    response.sendError(
                        HttpServletResponse.SC_FORBIDDEN,
                        "Forbidden"
                    )
                )
            )

.authorizeHttpRequests(auth -> auth
    .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()

    .requestMatchers(
        HttpMethod.POST,
        "/api/auth/login",
        "/api/auth/refresh"
    ).permitAll()

    .requestMatchers(
        HttpMethod.GET,
        "/", "/index.html", "/app.js", "/style.css",
        "/lecturer.html", "/lecturer.js", "/lecturer.css",
        "/favicon.ico"
    ).permitAll()

    // Only lecturers can register students; student self-registration is disabled
    .requestMatchers(HttpMethod.POST, "/api/users").hasRole("LECTURER")
    .requestMatchers("/api/lecturer/**").hasRole("LECTURER")

    .requestMatchers(HttpMethod.GET, "/api/users").denyAll()

    .requestMatchers(HttpMethod.DELETE, "/api/users/**").denyAll()

    .requestMatchers("/api/ai/**").authenticated()

    .anyRequest().authenticated()
)
            
            .addFilterBefore(
                jwtAuthenticationFilter,
                UsernamePasswordAuthenticationFilter.class
            );

        return http.build();
    }
}