package com.nutritrack.controller;

import com.nutritrack.dto.Requests;
import com.nutritrack.model.User;
import com.nutritrack.repository.UserRepository;
import com.nutritrack.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AuthController {

    private final AuthService authService;
    private final UserRepository userRepository;
    private final HttpSessionSecurityContextRepository securityContextRepository;

    public AuthController(AuthService authService, UserRepository userRepository,
                          HttpSessionSecurityContextRepository securityContextRepository) {
        this.authService = authService;
        this.userRepository = userRepository;
        this.securityContextRepository = securityContextRepository;
    }

    /** The page JavaScript calls this first and sends the token with every POST / PUT / DELETE. */
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName(), "token", token.getToken());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> register(@RequestBody Requests.Register request) {
        authService.register(request);
        return Map.of("success", true, "message", "Registration successful. Please log in.");
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Requests.Login request,
                                     HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        User user = authService.login(request, httpRequest.getRemoteAddr());

        // Only the user id is stored in the session
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                user.id(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);

        // Give the session a new id after login (protects against session fixation)
        httpRequest.getSession(true);
        httpRequest.changeSessionId();
        securityContextRepository.saveContext(context, httpRequest, httpResponse);

        return Map.of("success", true, "name", user.name(), "profileCompleted", user.profileCompleted());
    }

    @GetMapping("/auth/status")
    public Map<String, Object> status(Authentication authentication) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (authentication == null || !(authentication.getPrincipal() instanceof Long userId)) {
            result.put("loggedIn", false);
            return result;
        }
        User user = userRepository.findById(userId).orElse(null);
        result.put("loggedIn", user != null);
        if (user != null) {
            result.put("name", user.name());
            result.put("profileCompleted", user.profileCompleted());
        }
        return result;
    }
}
