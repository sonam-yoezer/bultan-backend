package com.bultan.bultan.auth;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import com.bultan.bultan.user.UserEntity;
import com.bultan.bultan.user.UserRepository;
import com.bultan.bultan.user.UserStatus;

/**
 * Re-checks the signed-in user against the database on every request, so that turning an account off,
 * changing its role or forcing a password change takes effect straight away, not at the next sign-in.
 */
public class SessionUserFilter extends OncePerRequestFilter {
	private final UserRepository users;
	private final ObjectMapper mapper;

	public SessionUserFilter(UserRepository users, ObjectMapper mapper) {
		this.users = users;
		this.mapper = mapper;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof AuthUser current) {
			UserEntity fresh = users.findById(current.id()).orElse(null);
			if (fresh == null || fresh.status != UserStatus.ACTIVE) {
				SecurityContextHolder.clearContext();
				if (request.getSession(false) != null) request.getSession(false).invalidate();
			} else {
				AuthUser updated = AuthUser.of(fresh);
				SecurityContext context = SecurityContextHolder.createEmptyContext();
				context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(updated, null, updated.getAuthorities()));
				SecurityContextHolder.setContext(context);

				if (fresh.mustChangePassword && !allowedWhileChanging(request)) {
					response.setStatus(403);
					response.setContentType("application/json;charset=UTF-8");
					mapper.writeValue(response.getOutputStream(), Map.of(
							"message", "Please choose a new password before you continue.",
							"code", "PASSWORD_CHANGE_REQUIRED"));
					return;
				}
			}
		}
		chain.doFilter(request, response);
	}

	private static boolean allowedWhileChanging(HttpServletRequest request) {
		String path = request.getRequestURI();
		String method = request.getMethod();
		return "OPTIONS".equals(method)
				|| ("POST".equals(method) && (path.equals("/auth/change-password") || path.equals("/auth/sign-out")))
				|| ("GET".equals(method) && path.equals("/auth/session"));
	}
}
