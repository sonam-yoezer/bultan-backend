package com.bultan.bultan.audit;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

import com.bultan.bultan.auth.AuthUser;

/**
 * Sits first in the security chain so it sees every request, including ones rejected with 401/403.
 * The user is read from the session because the security context is already cleared when the response is done.
 */
public class AuditFilter extends OncePerRequestFilter {
	private final AuditService audit;

	public AuditFilter(AuditService audit) {
		this.audit = audit;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		AuditService.Actor before = actor(request);
		try {
			chain.doFilter(request, response);
		} finally {
			AuditService.Actor after = actor(request);
			AuditService.Actor who = after != null ? after : before;
			int status = response.getStatus();
			if (shouldLog(request, who, status)) audit.http(who, request, status);
		}
	}

	private static boolean shouldLog(HttpServletRequest request, AuditService.Actor who, int status) {
		String method = request.getMethod();
		String path = request.getRequestURI();
		if ("OPTIONS".equals(method)) return false;
		if (path.startsWith("/files/") || path.startsWith("/actuator") || path.equals("/error")) return false;
		if ("GET".equals(method) && path.equals("/auth/session") && status < 400) return false;
		// Anonymous reads of public content are noise; everything else is recorded.
		return !"GET".equals(method) || who != null || status >= 400;
	}

	private static AuditService.Actor actor(HttpServletRequest request) {
		HttpSession session = request.getSession(false);
		if (session == null) return null;
		try {
			Object ctx = session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
			if (ctx instanceof SecurityContext sc && sc.getAuthentication() != null
					&& sc.getAuthentication().getPrincipal() instanceof AuthUser u) {
				return AuditService.Actor.of(u);
			}
		} catch (IllegalStateException invalidated) {
			// session already invalidated (sign-out)
		}
		return null;
	}

	/** Upload tokens are bearer secrets: never write them to the log. */
	static String safePath(HttpServletRequest request) {
		String path = request.getRequestURI();
		if (path.startsWith("/uploads/")) return "/uploads/…";
		return path.length() > 300 ? path.substring(0, 300) : path;
	}
}
