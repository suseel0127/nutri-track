package com.nutritrack.controller;

import com.nutritrack.dto.Requests;
import com.nutritrack.dto.Responses;
import com.nutritrack.service.ProfileService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** The user id always comes from the login session, never from the browser. */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public Responses.Profile getProfile(@AuthenticationPrincipal Long userId) {
        return profileService.getProfile(userId);
    }

    @PutMapping
    public Responses.Profile updateProfile(@AuthenticationPrincipal Long userId, @RequestBody Requests.Profile request) {
        return profileService.updateProfile(userId, request);
    }
}
