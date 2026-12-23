package com.bultan.bultan.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class UserDtos {
	private UserDtos() {}

	/** What a user record looks like to someone else. Hidden contact fields are null and flagged. */
	public record UserView(
			String id, String name, String email, String phone, String address, String role, String status,
			String photoUrl, boolean hideEmail, boolean hidePhone, boolean hideAddress,
			boolean mustChangePassword, String lastLoginAt, String createdAt, String updatedAt) {}

	public record CreateStaffRequest(
			@NotBlank(message = "Enter the staff member’s name.") @Size(max = 120, message = "That name is too long.") String name,
			@NotBlank(message = "Enter an email address.") @Email(message = "Enter a valid email address.") @Size(max = 190) String email,
			@Size(max = 40, message = "That phone number is too long.") String phone,
			@Size(max = 255, message = "That address is too long.") String address) {}

	/** Admin edit of a staff member. Absent fields are left alone. */
	public record UpdateStaffRequest(
			@Size(min = 1, max = 120, message = "Enter a name (up to 120 characters).") String name,
			@Email(message = "Enter a valid email address.") @Size(max = 190) String email,
			@Size(max = 40, message = "That phone number is too long.") String phone,
			@Size(max = 255, message = "That address is too long.") String address) {}

	/** Own profile. Absent fields are left alone; an empty string clears phone, address and photo. */
	public record UpdateProfileRequest(
			@Size(min = 1, max = 120, message = "Enter a name (up to 120 characters).") String name,
			@Size(max = 40, message = "That phone number is too long.") String phone,
			@Size(max = 255, message = "That address is too long.") String address,
			@Size(max = 500) String photoUrl,
			Boolean hideEmail, Boolean hidePhone, Boolean hideAddress) {}

	public record StatusRequest(@NotBlank String status) {}

	public record CreatedStaff(UserView user, boolean emailSent) {}
}
