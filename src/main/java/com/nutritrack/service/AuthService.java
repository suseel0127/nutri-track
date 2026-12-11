package com.nutritrack.service;

import com.nutritrack.dto.Requests;
import com.nutritrack.exception.ApiException;
import com.nutritrack.model.User;
import com.nutritrack.repository.UserRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern NAME_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z .'-]*$");
    public static final int MIN_PASSWORD_LENGTH = 6;
    private static final int MAX_PASSWORD_LENGTH = 72; // BCrypt only uses the first 72 bytes

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final RateLimitService rateLimitService;
    // Used when the email does not exist, so a wrong email takes as long as a wrong password
    private final String dummyHash;

    public AuthService(UserRepository userRepository, BCryptPasswordEncoder passwordEncoder,
                       RateLimitService rateLimitService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.rateLimitService = rateLimitService;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-timing");
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public static String validateName(String name) {
        String cleaned = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (cleaned.isEmpty()) throw ApiException.badRequest("Name is required.");
        if (cleaned.length() > 100) throw ApiException.badRequest("Name must be at most 100 characters.");
        if (!NAME_PATTERN.matcher(cleaned).matches()) {
            throw ApiException.badRequest("Name may contain only letters, spaces, dots, apostrophes and hyphens.");
        }
        return cleaned;
    }

    public void register(Requests.Register request) {
        String name = validateName(request.name());
        String email = normalizeEmail(request.email());
        String password = request.password() == null ? "" : request.password();

        if (email.length() > 150 || !EMAIL_PATTERN.matcher(email).matches()) {
            throw ApiException.badRequest("Please enter a valid email address.");
        }
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw ApiException.badRequest("Password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        if (password.length() > MAX_PASSWORD_LENGTH) {
            throw ApiException.badRequest("Password must be at most " + MAX_PASSWORD_LENGTH + " characters.");
        }
        if (!password.equals(request.confirmPassword())) {
            throw ApiException.badRequest("Password and confirm password do not match.");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "An account with this email already exists.");
        }

        try {
            // BCrypt adds a random salt and hashes the password; the plain password is never stored
            userRepository.insert(name, email, passwordEncoder.encode(password));
        } catch (DuplicateKeyException e) {
            // Two registrations with the same email at the same moment
            throw new ApiException(HttpStatus.CONFLICT, "An account with this email already exists.");
        }
    }

    /** Returns the user if the email and password are correct. */
    public User login(Requests.Login request, String ipAddress) {
        String email = normalizeEmail(request.email());
        String password = request.password() == null ? "" : request.password();
        String emailKey = "email:" + email;
        String ipKey = "ip:" + ipAddress;

        if (rateLimitService.isLoginBlocked(emailKey) || rateLimitService.isLoginBlocked(ipKey)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed login attempts. Please try again in a few minutes.");
        }

        User user = userRepository.findByEmail(email).orElse(null);
        boolean passwordOk = passwordEncoder.matches(password, user != null ? user.passwordHash() : dummyHash);

        if (user == null || !passwordOk) {
            rateLimitService.recordLoginFailure(emailKey);
            rateLimitService.recordLoginFailure(ipKey);
            // Same message for wrong email and wrong password
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
        }
        rateLimitService.clearLoginFailures(emailKey);
        return user;
    }
}
