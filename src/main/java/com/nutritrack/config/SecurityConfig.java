package com.nutritrack.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import java.io.IOException;

/**
 * Security rules:
 * - Logged-in state is kept in the HTTP session (no JWT).
 * - Every POST / PUT / DELETE must send the CSRF token (from GET /api/csrf).
 * - Every /api/ URL needs login, except the few listed as permitAll.
 * - HTML, CSS and JS files are public; the JavaScript sends users to login when needed.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public HttpSessionSecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   HttpSessionSecurityContextRepository contextRepository) throws Exception {
        http
                .securityContext(context -> context.securityContextRepository(contextRepository))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/register", "/api/login", "/api/csrf",
                                "/api/auth/status", "/api/health").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, e) ->
                                writeJson(response, 401, "Please log in to continue."))
                        .accessDeniedHandler((request, response, e) ->
                                writeJson(response, 403, "Your session has expired. Please refresh the page and try again.")))
                .logout(logout -> logout
                        .logoutUrl("/api/logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .logoutSuccessHandler((request, response, auth) ->
                                writeJson(response, 200, "Logged out.")))
                // Cache headers are set by ApiRequestFilter (no-store for /api, normal caching for CSS/JS)
                .headers(headers -> headers.cacheControl(cache -> cache.disable()))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable());
        return http.build();
    }

    private static void writeJson(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"success\":" + (status == 200) + ",\"message\":\"" + message + "\"}");
    }
}
