package com.example.reclaimbackend.service;

import com.example.reclaimbackend.config.JwtUtil;
import com.example.reclaimbackend.dto.LoginRequest;
import com.example.reclaimbackend.dto.LoginResponse;
import com.example.reclaimbackend.dto.ResetPasswordRequest;
import com.example.reclaimbackend.dto.SendOtpRequest;
import com.example.reclaimbackend.dto.VerifyOtpRequest;
import com.example.reclaimbackend.model.EmailChange;
import com.example.reclaimbackend.model.PasswordResetToken;
import com.example.reclaimbackend.model.PendingRegistration;
import com.example.reclaimbackend.model.User;
import com.example.reclaimbackend.repository.EmailChangeRepository;
import com.example.reclaimbackend.repository.PasswordResetTokenRepository;
import com.example.reclaimbackend.repository.PendingRegistrationRepository;
import com.example.reclaimbackend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

/**
 * Login, signup, password reset, and email change.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PendingRegistrationRepository pendingRegistrationRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final EmailChangeRepository emailChangeRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final EmailService emailService;
    private final AttemptLimiter attemptLimiter;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${otp.expiry.minutes:10}")
    private long otpExpiryMinutes = 10;

    @Value("${otp.max.attempts:5}")
    private int otpMaxAttempts = 5;

    @Value("${otp.resend.seconds:60}")
    private long otpResendSeconds = 60;

    @Value("${otp.max.per.hour:5}")
    private int otpMaxPerHour = 5;

    @Value("${login.max.attempts:5}")
    private int loginMaxAttempts = 5;

    @Value("${login.lock.minutes:5}")
    private long loginLockMinutes = 5;

    // ---
    // Login
    // ---

    /**
     * Checks email and password, then returns a token.
     *
     * @param request email and password
     * @return a token for the user
     * @throws ResponseStatusException 401 if email or password is wrong
     * @throws ResponseStatusException 429 after too many wrong passwords
     */
    public LoginResponse login(LoginRequest request) {
        // Unknown emails count too, so the limit does not show who has an account.
        String limitKey = loginKey(request.getEmail());
        if (!attemptLimiter.tryUse(limitKey, loginMaxAttempts,
                Duration.ofMinutes(loginLockMinutes))) {
            log.warn("Login paused: too many attempts for — {}", request.getEmail());
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many attempts. Please wait a few minutes.");
        }

        // Look up the user
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> {
                    log.warn("Login failed: email not found — {}", request.getEmail());
                    return new ResponseStatusException(
                            HttpStatus.UNAUTHORIZED,
                            "Invalid email or password");
                });

        // Check the password
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            log.warn("Login failed: incorrect password for — {}", request.getEmail());
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Invalid email or password");
        }

        attemptLimiter.clear(limitKey);

        // Make a token
        String token = jwtUtil.generateToken(user.getId(), user.getEmail(), user.getTokenVersion());

        log.info("Login successful for user: {} (ID: {})",
                user.getEmail(), user.getId());

        return new LoginResponse(token);
    }

    // ---
    // Sign-up code
    // ---

    /**
     * Saves the signup details and emails a 6-digit code.
     * Replaces any older pending record. The user is not created yet.
     *
     * @param request the signup details
     * @throws ResponseStatusException 409 if the email already has an account
     * @throws ResponseStatusException 429 if codes are requested too often
     */
    public void startRegistration(SendOtpRequest request) {
        String email = Emails.normalize(request.getEmail());
        if (userRepository.existsByEmailIgnoreCase(request.getEmail())) {
            log.warn("OTP request failed: email already exists — {}", request.getEmail());
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email is already registered");
        }

        requireCodeAllowed(email);

        // Drop any leftover pending record for this email.
        pendingRegistrationRepository.deleteByEmail(email);

        String code = generateOtp();
        Instant now = Instant.now();
        PendingRegistration pending = PendingRegistration.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .name(request.getName())
                .phoneNumber(request.getPhoneNumber())
                .profilePictureUrl(request.getProfilePictureUrl())
                .otpHash(passwordEncoder.encode(code))
                .attempts(0)
                .createdAt(now)
                .expiresAt(now.plus(otpExpiryMinutes, ChronoUnit.MINUTES))
                .build();

        pendingRegistrationRepository.save(pending);
        sendCode(email, () -> emailService.sendOtpEmail(request.getEmail(), code));
        log.info("Registration OTP issued for {}", request.getEmail());
    }

    /**
     * Sends a new code for a signup that is still pending.
     *
     * @param email the email waiting to be checked
     * @throws ResponseStatusException 400 if there is no pending signup
     * @throws ResponseStatusException 429 if codes are requested too often
     */
    public void resendOtp(String email) {
        PendingRegistration pending = pendingRegistrationRepository
                .findByEmail(Emails.normalize(email))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "No pending registration for this email"));
        requireCodeAllowed(email);

        String code = generateOtp();
        Instant now = Instant.now();
        pending.setOtpHash(passwordEncoder.encode(code));
        pending.setAttempts(0);
        pending.setExpiresAt(now.plus(otpExpiryMinutes, ChronoUnit.MINUTES));
        pendingRegistrationRepository.save(pending);

        sendCode(email, () -> emailService.sendOtpEmail(email, code));
        log.info("Registration OTP resent for {}", email);
    }

    /**
     * Checks the code, then creates the user and returns a token.
     *
     * @param request the email and code
     * @return a token so the user is signed in
     * @throws ResponseStatusException 400/410/429 if the code is bad, expired, or tried too often
     */
    public LoginResponse verifyRegistration(VerifyOtpRequest request) {
        PendingRegistration pending = pendingRegistrationRepository
                .findByEmail(Emails.normalize(request.getEmail()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "No pending registration for this email"));

        // Keep the record when the code is expired or locked, so Resend can renew it.
        if (pending.getExpiresAt() == null || pending.getExpiresAt().isBefore(Instant.now())) {
            throw new ResponseStatusException(
                    HttpStatus.GONE, "Verification code expired. Please request a new one.");
        }

        if (pending.getAttempts() >= otpMaxAttempts) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many incorrect attempts. Please request a new code.");
        }

        if (!passwordEncoder.matches(request.getCode(), pending.getOtpHash())) {
            pending.setAttempts(pending.getAttempts() + 1);
            pendingRegistrationRepository.save(pending);
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid verification code");
        }

        // Stop if someone else registered this email first.
        if (userRepository.existsByEmailIgnoreCase(pending.getEmail())) {
            pendingRegistrationRepository.delete(pending);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email is already registered");
        }

        User user = User.builder()
                .email(pending.getEmail())
                .password(pending.getPasswordHash())
                .name(pending.getName())
                .phoneNumber(pending.getPhoneNumber())
                .profilePictureUrl(pending.getProfilePictureUrl())
                .build();

        User savedUser;
        try {
            savedUser = userRepository.save(user);
        } catch (DuplicateKeyException e) {
            // Another signup for this email finished between the check and the save.
            pendingRegistrationRepository.delete(pending);
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email is already registered");
        }
        pendingRegistrationRepository.delete(pending);

        String token = jwtUtil.generateToken(
                savedUser.getId(), savedUser.getEmail(), savedUser.getTokenVersion());
        log.info("Registration finalized via OTP: {} (ID: {})",
                savedUser.getEmail(), savedUser.getId());

        return new LoginResponse(token);
    }

    // ---
    // Forgot password
    // ---

    /**
     * Emails a reset code. Stops with 404 if the email is unknown,
     * or 429 if codes are requested too often.
     */
    public void startPasswordReset(String email) {
        Optional<User> user = userRepository.findByEmail(email);
        if (user.isEmpty()) {
            log.info("Password reset requested for unknown email — {}", email);
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "No account found with this email");
        }

        requireCodeAllowed(email);
        passwordResetTokenRepository.deleteByEmail(Emails.normalize(email));

        String code = generateOtp();
        Instant now = Instant.now();
        PasswordResetToken token = PasswordResetToken.builder()
                .email(Emails.normalize(email))
                .otpHash(passwordEncoder.encode(code))
                .attempts(0)
                .verified(false)
                .resetToken(null)
                .createdAt(now)
                .expiresAt(now.plus(otpExpiryMinutes, ChronoUnit.MINUTES))
                .build();

        passwordResetTokenRepository.save(token);
        sendCode(email, () -> emailService.sendPasswordResetEmail(email, code));
        log.info("Password reset OTP issued for {}", email);
    }

    /**
     * Checks the reset code and returns a token used to set a new password.
     *
     * @param request the email and code
     * @return the reset token
     * @throws ResponseStatusException 400/410/429 if the code is bad, expired, or tried too often
     */
    public String verifyPasswordResetOtp(VerifyOtpRequest request) {
        PasswordResetToken token = passwordResetTokenRepository
                .findByEmail(Emails.normalize(request.getEmail()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "No password reset request for this email"));

        if (token.getExpiresAt() == null || token.getExpiresAt().isBefore(Instant.now())) {
            passwordResetTokenRepository.delete(token);
            throw new ResponseStatusException(
                    HttpStatus.GONE, "Reset code expired. Please request a new one.");
        }

        if (token.getAttempts() >= otpMaxAttempts) {
            passwordResetTokenRepository.delete(token);
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many incorrect attempts. Please request a new code.");
        }

        if (!passwordEncoder.matches(request.getCode(), token.getOtpHash())) {
            token.setAttempts(token.getAttempts() + 1);
            passwordResetTokenRepository.save(token);
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid reset code");
        }

        String resetToken = UUID.randomUUID().toString() + UUID.randomUUID();
        Instant now = Instant.now();
        token.setVerified(true);
        token.setResetToken(resetToken);
        token.setAttempts(0);
        token.setExpiresAt(now.plus(otpExpiryMinutes, ChronoUnit.MINUTES));
        passwordResetTokenRepository.save(token);

        log.info("Password reset OTP verified for {}", request.getEmail());
        return resetToken;
    }

    /**
     * Checks the reset token, then saves the new password and ends older sessions.
     *
     * @param request email, reset token, and new password
     * @throws ResponseStatusException 400/410 if the token is bad or expired
     */
    public void resetPassword(ResetPasswordRequest request) {
        PasswordResetToken token = passwordResetTokenRepository
                .findByEmail(Emails.normalize(request.getEmail()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid or expired reset request"));

        if (!token.isVerified() || token.getResetToken() == null
                || !token.getResetToken().equals(request.getResetToken())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid or expired reset request");
        }

        if (token.getExpiresAt() == null || token.getExpiresAt().isBefore(Instant.now())) {
            passwordResetTokenRepository.delete(token);
            throw new ResponseStatusException(
                    HttpStatus.GONE, "Reset session expired. Please start over.");
        }

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Account no longer exists"));

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        // Signs out every device that used the old password.
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
        passwordResetTokenRepository.delete(token);
        // The owner proved who they are, so they can sign in right away.
        attemptLimiter.clear(loginKey(request.getEmail()));

        log.info("Password reset completed for {} (ID: {})",
                user.getEmail(), user.getId());
    }

    // ---
    // Email change
    // ---

    /**
     * Sends a code to the new address. The account keeps its old email until
     * the code is entered. Calling again sends a new code.
     *
     * @throws ResponseStatusException 409 if the email already has an account
     * @throws ResponseStatusException 429 if codes are requested too often
     */
    public void startEmailChange(String userId, String requestedEmail) {
        String email = Emails.normalize(requestedEmail);
        requireEmailFree(email);
        requireCodeAllowed(email);

        String code = generateOtp();
        emailChangeRepository.save(EmailChange.builder()
                .userId(userId)
                .newEmail(email)
                .otpHash(passwordEncoder.encode(code))
                .attempts(0)
                .expiresAt(Instant.now().plus(otpExpiryMinutes, ChronoUnit.MINUTES))
                .build());
        sendCode(email, () -> emailService.sendEmailChangeEmail(email, code));
        log.info("Email change OTP issued for user {}", userId);
    }

    /**
     * Checks the code, then saves the new email.
     *
     * @throws ResponseStatusException 400/410/429 if the code is bad, expired, or tried too often
     * @throws ResponseStatusException 409 if someone else took the email meanwhile
     */
    public void verifyEmailChange(String userId, VerifyOtpRequest request) {
        EmailChange change = emailChangeRepository.findById(userId)
                .filter(waiting -> waiting.getNewEmail().equals(
                        Emails.normalize(request.getEmail())))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "No email change waiting for this address"));

        if (change.getExpiresAt() == null || change.getExpiresAt().isBefore(Instant.now())) {
            throw new ResponseStatusException(
                    HttpStatus.GONE, "Verification code expired. Please request a new one.");
        }
        if (change.getAttempts() >= otpMaxAttempts) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many incorrect attempts. Please request a new code.");
        }
        if (!passwordEncoder.matches(request.getCode(), change.getOtpHash())) {
            change.setAttempts(change.getAttempts() + 1);
            emailChangeRepository.save(change);
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid verification code");
        }

        requireEmailFree(change.getNewEmail());
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"));
        user.setEmail(change.getNewEmail());
        try {
            userRepository.save(user);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email is already registered");
        }
        emailChangeRepository.delete(change);
        log.info("Email changed for user {}", userId);
    }

    private void requireEmailFree(String email) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email is already registered");
        }
    }

    /**
     * Stops with 429 if this address was just sent a code, or got too many this hour.
     * Each new code allows new guesses, so codes must be limited too.
     */
    private void requireCodeAllowed(String email) {
        if (!attemptLimiter.tryUse(codeWaitKey(email), 1, Duration.ofSeconds(otpResendSeconds))
                || !attemptLimiter.tryUse("code-hour:" + Emails.normalize(email),
                        otpMaxPerHour, Duration.ofHours(1))) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many code requests. Please wait before asking again.");
        }
    }

    /** Sends the code. If that fails, the user may try again without waiting. */
    private void sendCode(String email, Runnable send) {
        try {
            send.run();
        } catch (ResponseStatusException e) {
            attemptLimiter.clear(codeWaitKey(email));
            throw e;
        }
    }

    private static String loginKey(String email) {
        return "login:" + Emails.normalize(email);
    }

    private static String codeWaitKey(String email) {
        return "code-wait:" + Emails.normalize(email);
    }

    /** Makes a 6-digit code. */
    private String generateOtp() {
        return String.format("%06d", secureRandom.nextInt(1_000_000));
    }
}
