package com.bultan.bultan.user;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.bultan.bultan.audit.AuditService;
import com.bultan.bultan.auth.AuthUser;
import com.bultan.bultan.auth.PasswordPolicy;
import com.bultan.bultan.common.ApiException;
import com.bultan.bultan.mail.MailService;
import com.bultan.bultan.user.UserDtos.CreateStaffRequest;
import com.bultan.bultan.user.UserDtos.CreatedStaff;
import com.bultan.bultan.user.UserDtos.UpdateProfileRequest;
import com.bultan.bultan.user.UserDtos.UpdateStaffRequest;
import com.bultan.bultan.user.UserDtos.UserView;

@Service
public class UserService {
	private final UserRepository users;
	private final PasswordEncoder encoder;
	private final MailService mail;
	private final AuditService audit;

	public UserService(UserRepository users, PasswordEncoder encoder, MailService mail, AuditService audit) {
		this.users = users;
		this.encoder = encoder;
		this.mail = mail;
		this.audit = audit;
	}

	// ---- Views -----------------------------------------------------------------------------------

	/** Full view: the owner, or an admin. */
	public static UserView full(UserEntity u) {
		return build(u, false);
	}

	/** What staff may see: contact details the client chose to hide are blanked. */
	public static UserView forStaff(UserEntity u) {
		return build(u, u.role == Role.CLIENT);
	}

	private static UserView build(UserEntity u, boolean mask) {
		return new UserView(
				String.valueOf(u.id), u.name,
				mask && u.hideEmail ? null : u.email,
				mask && u.hidePhone ? null : u.phone,
				mask && u.hideAddress ? null : u.address,
				u.role.json(), u.status.name().toLowerCase(), u.photoUrl,
				u.hideEmail, u.hidePhone, u.hideAddress, u.mustChangePassword,
				u.lastLoginAt == null ? null : Instant.from(u.lastLoginAt).toString(),
				Instant.from(u.createdAt).toString(), Instant.from(u.updatedAt).toString());
	}

	// ---- Reading ---------------------------------------------------------------------------------

	public List<UserEntity> search(List<Role> roles, String q) {
		return users.search(roles, q == null ? "" : q.trim());
	}

	public UserEntity get(Long id) {
		return users.findById(id).orElseThrow(() -> ApiException.notFound("That user wasn’t found."));
	}

	// ---- Admin: staff ----------------------------------------------------------------------------

	public CreatedStaff createStaff(CreateStaffRequest in, AuthUser admin) {
		String email = in.email().trim().toLowerCase();
		if (users.emailExists(email)) throw ApiException.conflict("Someone already uses that email address.");

		String temporary = PasswordPolicy.temporary();
		UserEntity u = new UserEntity();
		u.name = in.name().trim();
		u.email = email;
		u.phone = blankToNull(in.phone());
		u.address = blankToNull(in.address());
		u.role = Role.STAFF;
		u.passwordHash = encoder.encode(temporary);
		u.mustChangePassword = true;
		u.createdBy = admin.id();
		users.save(u);

		boolean sent = mail.sendStaffPassword(u.email, u.name, temporary, false);
		audit.log("STAFF_CREATED", "User", u.id, "email=" + u.email + ", welcome email " + (sent ? "sent" : "NOT sent"));
		return new CreatedStaff(full(u), sent);
	}

	public UserEntity updateStaff(Long id, UpdateStaffRequest in) {
		UserEntity u = editableStaff(id);
		StringBuilder changed = new StringBuilder();
		if (in.name() != null && !in.name().trim().equals(u.name)) { u.name = in.name().trim(); changed.append("name "); }
		if (in.email() != null) {
			String email = in.email().trim().toLowerCase();
			if (!email.equalsIgnoreCase(u.email)) {
				if (users.emailExists(email)) throw ApiException.conflict("Someone already uses that email address.");
				u.email = email;
				changed.append("email ");
			}
		}
		if (in.phone() != null) { u.phone = blankToNull(in.phone()); changed.append("phone "); }
		if (in.address() != null) { u.address = blankToNull(in.address()); changed.append("address "); }
		u.updatedAt = OffsetDateTime.now();
		users.save(u);
		audit.log("USER_UPDATED", "User", u.id, "Staff fields changed: " + changed.toString().trim());
		return u;
	}

	public UserEntity setStatus(Long id, String status, AuthUser admin) {
		UserEntity u = get(id);
		if (u.role == Role.ADMIN) throw ApiException.forbidden("Administrator accounts can’t be changed here.");
		UserStatus next;
		try {
			next = UserStatus.valueOf(status.trim().toUpperCase());
		} catch (IllegalArgumentException e) {
			throw ApiException.badRequest("Status must be active or disabled.");
		}
		u.status = next;
		u.updatedAt = OffsetDateTime.now();
		users.save(u);
		audit.log("USER_STATUS_CHANGED", "User", u.id, "Now " + next.name().toLowerCase());
		return u;
	}

	public boolean resetStaffPassword(Long id) {
		UserEntity u = editableStaff(id);
		String temporary = PasswordPolicy.temporary();
		u.passwordHash = encoder.encode(temporary);
		u.mustChangePassword = true;
		u.failedAttempts = 0;
		u.lockedUntil = null;
		u.updatedAt = OffsetDateTime.now();
		users.save(u);
		boolean sent = mail.sendStaffPassword(u.email, u.name, temporary, true);
		audit.log("PASSWORD_RESET", "User", u.id, "Temporary password " + (sent ? "emailed" : "NOT emailed"));
		return sent;
	}

	private UserEntity editableStaff(Long id) {
		UserEntity u = get(id);
		if (u.role == Role.CLIENT) throw ApiException.forbidden("Client details can’t be edited. Clients manage their own profile.");
		if (u.role == Role.ADMIN) throw ApiException.forbidden("Administrator accounts can’t be changed here.");
		return u;
	}

	// ---- Own profile -----------------------------------------------------------------------------

	public UserEntity updateProfile(AuthUser me, UpdateProfileRequest in) {
		UserEntity u = get(me.id());
		StringBuilder changed = new StringBuilder();
		if (in.name() != null) { u.name = in.name().trim(); changed.append("name "); }
		if (in.phone() != null) { u.phone = blankToNull(in.phone()); changed.append("phone "); }
		if (in.address() != null) { u.address = blankToNull(in.address()); changed.append("address "); }
		if (in.photoUrl() != null) {
			String url = blankToNull(in.photoUrl());
			if (url != null && !safeUrl(url)) throw ApiException.badRequest("That photo link isn’t valid.");
			u.photoUrl = url;
			changed.append("photo ");
		}
		if (in.hideEmail() != null) { u.hideEmail = in.hideEmail(); changed.append("hideEmail=").append(in.hideEmail()).append(' '); }
		if (in.hidePhone() != null) { u.hidePhone = in.hidePhone(); changed.append("hidePhone=").append(in.hidePhone()).append(' '); }
		if (in.hideAddress() != null) { u.hideAddress = in.hideAddress(); changed.append("hideAddress=").append(in.hideAddress()).append(' '); }
		u.updatedAt = OffsetDateTime.now();
		users.save(u);
		audit.log("PROFILE_UPDATED", "User", u.id, changed.toString().trim());
		return u;
	}

	/** Photos are shown with a plain img tag: allow only http(s) links and the site's own paths. */
	public static boolean safeUrl(String url) {
		String lower = url.toLowerCase();
		return lower.startsWith("https://") || lower.startsWith("http://") || (lower.startsWith("/") && !lower.startsWith("//"));
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}
}
