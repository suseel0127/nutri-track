package com.nutritrack;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// We check passwords ourselves (AuthService), so Spring's default in-memory user is not needed
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class NutriTrackApplication {

    public static void main(String[] args) {
        SpringApplication.run(NutriTrackApplication.class, args);
    }
}
