package com.example.reclaimbackend.controller;

import com.example.reclaimbackend.dto.ChangeEmailRequest;
import com.example.reclaimbackend.dto.DeleteAccountRequest;
import com.example.reclaimbackend.dto.FcmTokenRequest;
import com.example.reclaimbackend.dto.UpdateProfileRequest;
import com.example.reclaimbackend.dto.UserResponse;
import com.example.reclaimbackend.dto.VerifyOtpRequest;
import com.example.reclaimbackend.service.AuthService;
import com.example.reclaimbackend.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Profile endpoints for the signed-in user.
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final AuthService authService;

    @GetMapping("/me")
    public ResponseEntity<UserResponse> getCurrentUser(Authentication authentication) {
        String userId = authentication.getName();
        return ResponseEntity.ok(userService.getProfile(userId));
    }

    @PutMapping("/me")
    public ResponseEntity<UserResponse> updateCurrentUser(
            @Valid @RequestBody UpdateProfileRequest request,
            Authentication authentication) {
        String userId = authentication.getName();
        return ResponseEntity.ok(userService.updateProfile(userId, request));
    }

    /**
     * Sends a code to the new email. Nothing changes until it is entered.
     */
    @PostMapping("/me/email/send-otp")
    public ResponseEntity<Map<String, String>> sendEmailChangeOtp(
            @Valid @RequestBody ChangeEmailRequest request,
            Authentication authentication) {
        authService.startEmailChange(authentication.getName(), request.getEmail());
        return ResponseEntity.ok(Map.of("message", "Verification code sent"));
    }

    /**
     * Checks the code and saves the new email.
     */
    @PostMapping("/me/email/verify-otp")
    public ResponseEntity<UserResponse> verifyEmailChangeOtp(
            @Valid @RequestBody VerifyOtpRequest request,
            Authentication authentication) {
        String userId = authentication.getName();
        authService.verifyEmailChange(userId, request);
        return ResponseEntity.ok(userService.getProfile(userId));
    }

    @PutMapping("/me/fcm-token")
    public ResponseEntity<Void> updateFcmToken(
            @Valid @RequestBody FcmTokenRequest request,
            Authentication authentication) {
        String userId = authentication.getName();
        userService.updateFcmToken(userId, request.getToken());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/me")
    public ResponseEntity<Void> deleteCurrentUser(
            @Valid @RequestBody DeleteAccountRequest request,
            Authentication authentication) {
        String userId = authentication.getName();
        userService.deleteAccount(userId, request.getName(), request.getPassword());
        return ResponseEntity.noContent().build();
    }
}
