package com.bultan.bultan.auth;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.bultan.bultan.auth.AuthDtos.ChangePasswordRequest;
import com.bultan.bultan.auth.AuthDtos.RegisterRequest;
import com.bultan.bultan.auth.AuthDtos.SessionView;
import com.bultan.bultan.auth.AuthDtos.SignInRequest;
import com.bultan.bultan.common.ApiException;
import com.bultan.bultan.common.Data;

@RestController
@RequestMapping("/auth")
public class AuthController {
	private final AuthService auth;

	public AuthController(AuthService auth) {
		this.auth = auth;
	}

	@PostMapping("/sign-in")
	public Data<SessionView> signIn(@Valid @RequestBody SignInRequest body, HttpServletRequest request, HttpServletResponse response) {
		return Data.of(auth.signIn(body, request, response));
	}

	/** Clients sign themselves up. Staff are added by an admin; the first admin is seeded in the database. */
	@PostMapping("/register")
	@org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.CREATED)
	public Data<SessionView> register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
		return Data.of(auth.register(body, request, response));
	}

	/** { data: Session } when signed in, { data: null } when not. */
	@GetMapping("/session")
	public Map<String, Object> session(HttpServletRequest request) {
		AuthUser user = currentUser();
		SessionView view = user == null ? null : auth.sessionOf(user, request);
		return java.util.Collections.singletonMap("data", view);
	}

	@PostMapping("/sign-out")
	public ResponseEntity<Void> signOut(HttpServletRequest request) {
		auth.signOut(request);
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/change-password")
	public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest body, HttpServletRequest request, HttpServletResponse response) {
		AuthUser user = currentUser();
		if (user == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in.");
		auth.changePassword(body, user, request, response);
		return ResponseEntity.noContent().build();
	}

	static AuthUser currentUser() {
		Authentication a = SecurityContextHolder.getContext().getAuthentication();
		return a != null && a.getPrincipal() instanceof AuthUser u ? u : null;
	}
}
