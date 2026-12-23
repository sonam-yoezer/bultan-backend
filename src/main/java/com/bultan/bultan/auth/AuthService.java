package com.bultan.bultan.auth;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;

import com.bultan.bultan.audit.AuditService;
import com.bultan.bultan.auth.AuthDtos.ChangePasswordRequest;
import com.bultan.bultan.auth.AuthDtos.RegisterRequest;
import com.bultan.bultan.auth.AuthDtos.SessionUser;
import com.bultan.bultan.auth.AuthDtos.SessionView;
import com.bultan.bultan.auth.AuthDtos.SignInRequest;
import com.bultan.bultan.common.ApiException;
import com.bultan.bultan.config.AppProperties;
import com.bultan.bultan.user.Role;
import com.bultan.bultan.user.UserEntity;
import com.bultan.bultan.user.UserRepository;
import com.bultan.bultan.user.UserStatus;

@Service
public class AuthService {
	static final String BAD_LOGIN = "That email and password don’t match. Check them and try again.";
	private static final Duration DEFAULT_SESSION = Duration.ofHours(8);

	private final UserRepository users;
	private final PasswordEncoder encoder;
	private final AuditService audit;
	private final AppProperties props;
	private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
	/** Compared against when the email is unknown, so response time doesn't reveal which emails exist. */
	private final String dummyHash;

	public AuthService(UserRepository users, PasswordEncoder encoder, AuditService audit, AppProperties props) {
		this.users = users;
		this.encoder = encoder;
		this.audit = audit;
		this.props = props;
		this.dummyHash = encoder.encode("not-a-real-password-1");
	}

	public SessionView signIn(SignInRequest in, HttpServletRequest request, HttpServletResponse response) {
		String email = in.email().trim();
		UserEntity user = users.findByEmail(email).orElse(null);

		if (user == null) {
			encoder.matches(in.password(), dummyHash);
			audit.record(null, "LOGIN_FAILED", "User", null, "FAILED", "Unknown email: " + email);
			throw new ApiException(HttpStatus.UNAUTHORIZED, BAD_LOGIN);
		}
		AuditService.Actor actor = new AuditService.Actor(user.id, user.email, user.role.name());

		if (user.lockedUntil != null && user.lockedUntil.isAfter(OffsetDateTime.now())) {
			long minutes = Math.max(1, Duration.between(OffsetDateTime.now(), user.lockedUntil).toMinutes() + 1);
			audit.record(actor, "LOGIN_LOCKED", "User", user.id, "DENIED", "Sign-in attempted while locked");
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again in " + minutes + " minute" + (minutes == 1 ? "" : "s") + ".");
		}

		if (!encoder.matches(in.password(), user.passwordHash)) {
			user.failedAttempts++;
			if (user.failedAttempts >= props.auth().maxFailedAttempts()) {
				user.lockedUntil = OffsetDateTime.now().plusMinutes(props.auth().lockMinutes());
				user.failedAttempts = 0;
				audit.record(actor, "ACCOUNT_LOCKED", "User", user.id, "DENIED", "Locked after repeated wrong passwords");
			}
			users.save(user);
			audit.record(actor, "LOGIN_FAILED", "User", user.id, "FAILED", "Wrong password");
			throw new ApiException(HttpStatus.UNAUTHORIZED, BAD_LOGIN);
		}

		if (user.status != UserStatus.ACTIVE) {
			audit.record(actor, "LOGIN_BLOCKED", "User", user.id, "DENIED", "Account is turned off");
			throw new ApiException(HttpStatus.FORBIDDEN, "This account is turned off. Please contact Builtan Home.");
		}

		user.failedAttempts = 0;
		user.lockedUntil = null;
		user.lastLoginAt = OffsetDateTime.now();
		users.save(user);

		boolean remember = Boolean.TRUE.equals(in.rememberMe());
		SessionView session = establishSession(user, remember, request, response);
		audit.record(actor, "LOGIN_SUCCESS", "User", user.id, "SUCCESS", remember ? "Remember me" : null);
		return session;
	}

	public SessionView register(RegisterRequest in, HttpServletRequest request, HttpServletResponse response) {
		PasswordPolicy.check(in.password());
		String email = in.email().trim().toLowerCase();
		if (users.emailExists(email)) throw ApiException.conflict("An account with that email already exists. Try signing in.");

		UserEntity u = new UserEntity();
		u.name = in.name().trim();
		u.email = email;
		u.phone = in.phone() == null || in.phone().isBlank() ? null : in.phone().trim();
		u.passwordHash = encoder.encode(in.password());
		u.role = Role.CLIENT;
		u.lastLoginAt = OffsetDateTime.now();
		users.save(u);

		AuditService.Actor actor = new AuditService.Actor(u.id, u.email, u.role.name());
		audit.record(actor, "REGISTER", "User", u.id, "SUCCESS", "Client self-registration");
		return establishSession(u, false, request, response);
	}

	public void changePassword(ChangePasswordRequest in, AuthUser current, HttpServletRequest request, HttpServletResponse response) {
		UserEntity user = users.findById(current.id()).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in again."));
		AuditService.Actor actor = new AuditService.Actor(user.id, user.email, user.role.name());
		if (!encoder.matches(in.currentPassword(), user.passwordHash)) {
			audit.record(actor, "PASSWORD_CHANGE_FAILED", "User", user.id, "FAILED", "Wrong current password");
			throw ApiException.badRequest("Your current password isn’t right.");
		}
		PasswordPolicy.check(in.newPassword());
		if (in.newPassword().equals(in.currentPassword())) throw ApiException.badRequest("Choose a password you haven’t used just now.");

		user.passwordHash = encoder.encode(in.newPassword());
		user.mustChangePassword = false;
		user.updatedAt = OffsetDateTime.now();
		users.save(user);

		establishSession(user, false, request, response);
		audit.record(actor, "PASSWORD_CHANGED", "User", user.id, "SUCCESS", null);
	}

	public void signOut(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		if (session != null) {
			audit.log("LOGOUT", "User", null, null);
			session.invalidate();
		}
		SecurityContextHolder.clearContext();
	}

	public SessionView sessionOf(AuthUser current, HttpServletRequest request) {
		UserEntity user = users.findById(current.id()).orElse(null);
		if (user == null) return null;
		HttpSession session = request.getSession(false);
		Duration left = session == null ? DEFAULT_SESSION : Duration.ofSeconds(session.getMaxInactiveInterval());
		return view(user, left);
	}

	/** Starts a fresh session (new id, so an old one can't be reused) holding this user. */
	private SessionView establishSession(UserEntity user, boolean remember, HttpServletRequest request, HttpServletResponse response) {
		HttpSession session = request.getSession(true);
		request.changeSessionId();
		Duration length = remember ? Duration.ofDays(props.auth().rememberDays()) : DEFAULT_SESSION;
		session.setMaxInactiveInterval((int) length.toSeconds());

		AuthUser principal = AuthUser.of(user);
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
		SecurityContextHolder.setContext(context);
		contextRepository.saveContext(context, request, response);
		return view(user, length);
	}

	private static SessionView view(UserEntity u, Duration length) {
		return new SessionView(
				new SessionUser(String.valueOf(u.id), u.name, u.email, u.role.json(), u.photoUrl),
				Instant.now().plus(length).toString(),
				u.mustChangePassword);
	}
}
