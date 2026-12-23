package com.bultan.bultan.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {
	private AuthDtos() {}

	public record SignInRequest(
			@NotBlank(message = "Enter your email address.") @Size(max = 190) String email,
			@NotBlank(message = "Enter your password.") @Size(max = 200) String password,
			Boolean rememberMe) {}

	public record RegisterRequest(
			@NotBlank(message = "Enter your name.") @Size(max = 120, message = "That name is too long.") String name,
			@NotBlank(message = "Enter your email address.") @Email(message = "Enter a valid email address.") @Size(max = 190) String email,
			@Size(max = 40, message = "That phone number is too long.") String phone,
			@NotBlank(message = "Choose a password.") @Size(max = 200) String password) {}

	public record ChangePasswordRequest(
			@NotBlank(message = "Enter your current password.") @Size(max = 200) String currentPassword,
			@NotBlank(message = "Choose a new password.") @Size(max = 200) String newPassword) {}

	public record SessionUser(String id, String name, String email, String role, String photoUrl) {}

	public record SessionView(SessionUser user, String expiresAt, boolean mustChangePassword) {}
}
