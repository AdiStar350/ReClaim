package com.example.reclaimbackend.repository;

import com.example.reclaimbackend.model.User;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Users in MongoDB.
 */
@Repository
public interface UserRepository extends MongoRepository<User, String> {

    /** Every account with this email, ignoring case. Older data may hold more than one. */
    List<User> findAllByEmailIgnoreCase(String email);

    /**
     * Finds a user by email, ignoring case. An exact match wins.
     *
     * @param email the email
     * @return the user, or empty
     */
    default Optional<User> findByEmail(String email) {
        List<User> found = findAllByEmailIgnoreCase(email);
        return found.stream()
                .filter(user -> email.equals(user.getEmail()))
                .findFirst()
                .or(() -> found.stream().findFirst());
    }

    /** Users signed in on the device with this push token. */
    List<User> findAllByFcmToken(String fcmToken);

    /**
     * Whether this email already has an account, ignoring case.
     *
     * @param email the email
     * @return {@code true} if taken
     */
    boolean existsByEmailIgnoreCase(String email);
}
