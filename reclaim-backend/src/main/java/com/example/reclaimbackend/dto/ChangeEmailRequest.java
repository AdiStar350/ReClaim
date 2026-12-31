package com.example.reclaimbackend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The new email the signed-in user wants. A code is sent to it first.
 */
@Getter
@Setter
@NoArgsConstructor
public class ChangeEmailRequest {

    @NotBlank(message = "Email is required")
    @Email(message = "Email must be a valid email address")
    private String email;
}
