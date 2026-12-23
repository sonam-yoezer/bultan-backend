package com.bultan.bultan.user;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table app_user. Public fields: this class only maps rows, rules live in the services. */
@Entity
@Table(name = "app_user")
public class UserEntity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	public Long id;

	public String name;
	public String email;
	public String phone;
	public String address;

	@Column(name = "password_hash")
	public String passwordHash;

	@Enumerated(EnumType.STRING)
	public Role role;

	@Enumerated(EnumType.STRING)
	public UserStatus status = UserStatus.ACTIVE;

	@Column(name = "must_change_password")
	public boolean mustChangePassword;

	@Column(name = "photo_url")
	public String photoUrl;

	@Column(name = "hide_email")
	public boolean hideEmail;

	@Column(name = "hide_phone")
	public boolean hidePhone;

	@Column(name = "hide_address")
	public boolean hideAddress;

	@Column(name = "failed_attempts")
	public int failedAttempts;

	@Column(name = "locked_until")
	public OffsetDateTime lockedUntil;

	@Column(name = "last_login_at")
	public OffsetDateTime lastLoginAt;

	@Column(name = "created_by")
	public Long createdBy;

	@Column(name = "created_at")
	public OffsetDateTime createdAt = OffsetDateTime.now();

	@Column(name = "updated_at")
	public OffsetDateTime updatedAt = OffsetDateTime.now();
}
