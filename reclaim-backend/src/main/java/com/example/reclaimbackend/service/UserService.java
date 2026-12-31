package com.example.reclaimbackend.service;

import com.example.reclaimbackend.dto.UpdateProfileRequest;
import com.example.reclaimbackend.dto.UserResponse;
import com.example.reclaimbackend.model.Item;
import com.example.reclaimbackend.model.User;
import com.example.reclaimbackend.repository.ClaimRepository;
import com.example.reclaimbackend.repository.EmailChangeRepository;
import com.example.reclaimbackend.repository.ItemRepository;
import com.example.reclaimbackend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

/**
 * Profile reads, updates, and account deletion.
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final ItemRepository itemRepository;
    private final ClaimRepository claimRepository;
    private final PasswordEncoder passwordEncoder;
    private final FirebaseStorageService firebaseStorageService;
    private final EmailChangeRepository emailChangeRepository;
    private final ReportCleanupService reportCleanupService;
    private final TransactionTemplate transactionTemplate;

    public UserResponse getProfile(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"));
        return toResponse(user);
    }

    /**
     * Saves name, phone, and photo. The email changes only through a code,
     * see {@link AuthService#verifyEmailChange}.
     */
    public UserResponse updateProfile(String userId, UpdateProfileRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"));

        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            String email = Emails.normalize(request.getEmail());
            if (!email.equalsIgnoreCase(user.getEmail())) {
                // A new address must be proven with a code first.
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Use /api/users/me/email/send-otp to change the email");
            }
        }

        if (request.getName() != null && !request.getName().isBlank()) {
            user.setName(request.getName().trim());
        }

        if (request.getPhoneNumber() != null) {
            user.setPhoneNumber(request.getPhoneNumber().trim());
        }

        if (request.getProfilePictureUrl() != null) {
            String url = request.getProfilePictureUrl().trim();
            String newUrl = url.isEmpty() ? null : url;
            String previousUrl = user.getProfilePictureUrl();
            if (!Objects.equals(blankToNull(previousUrl), newUrl)) {
                firebaseStorageService.deleteReplacedImage(previousUrl, newUrl, userId);
            }
            user.setProfilePictureUrl(newUrl);
        }

        return toResponse(userRepository.save(user));
    }

    public User getUserEntity(String userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"));
    }

    /**
     * Saves the device token used to send this user notifications.
     * A device belongs to one user at a time, so anyone else loses this token.
     */
    public void updateFcmToken(String userId, String fcmToken) {
        User user = getUserEntity(userId);
        for (User other : userRepository.findAllByFcmToken(fcmToken)) {
            if (!userId.equals(other.getId())) {
                other.setFcmToken(null);
                userRepository.save(other);
            }
        }
        user.setFcmToken(fcmToken);
        userRepository.save(user);
    }

    /**
     * Deletes the user after checking name and password.
     * Also removes their items, claims, and photos, and closes private found
     * reports aimed at their lost items.
     */
    public void deleteAccount(String userId, String name, String password) {
        User user = getUserEntity(userId);

        if (name == null || !name.trim().equalsIgnoreCase(user.getName())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Name does not match account");
        }
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Incorrect password");
        }

        List<Item> items = itemRepository.findByOwnerId(userId);
        transactionTemplate.executeWithoutResult(status -> {
            items.forEach(reportCleanupService::deleteReport);
            claimRepository.findByClaimantId(userId).forEach(claimRepository::delete);
            emailChangeRepository.deleteById(userId);
            userRepository.delete(user);
        });

        // Photos last: a deleted file cannot be brought back if the rest fails.
        items.forEach(item ->
                firebaseStorageService.deleteUnusedImage(item.getImageUrl(), item.getId()));
        firebaseStorageService.deleteUnusedImage(user.getProfilePictureUrl(), userId);
    }

    private UserResponse toResponse(User user) {
        return UserResponse.builder()
                .id(user.getId())
                .email(user.getEmail())
                .name(user.getName())
                .phoneNumber(user.getPhoneNumber())
                .profilePictureUrl(user.getProfilePictureUrl())
                .build();
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
