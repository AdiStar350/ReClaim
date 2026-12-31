package com.example.reclaimbackend.repository;

import com.example.reclaimbackend.model.EmailChange;
import org.springframework.data.mongodb.repository.MongoRepository;

/**
 * Email changes waiting for a code. The id is the user's id.
 */
public interface EmailChangeRepository extends MongoRepository<EmailChange, String> {
}
