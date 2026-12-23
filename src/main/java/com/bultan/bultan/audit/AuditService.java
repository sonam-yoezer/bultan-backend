package com.bultan.bultan.audit;

import java.util.concurrent.Executor;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.bultan.bultan.auth.AuthUser;

/**
 * Records who did what, from which IP and where. Request details are captured on the request thread;
 * the location lookup and the insert may then run on a separate executor so the user never waits for them.
 */
@Service
public class AuditService {
	private static final Logger log = LoggerFactory.getLogger(AuditService.class);

	public record Actor(Long id, String email, String role) {
		public static Actor of(AuthUser u) { return u == null ? null : new Actor(u.id(), u.email(), u.role().name()); }
	}

	private final AuditRepository repository;
	private final GeoLocationService geo;
	private final Executor executor;

	public AuditService(AuditRepository repository, GeoLocationService geo, @Qualifier("auditExecutor") Executor executor) {
		this.repository = repository;
		this.geo = geo;
		this.executor = executor;
	}

	/** A business event by the signed-in user of the current request, e.g. STAFF_CREATED. */
	public void log(String action, String entityType, Object entityId, String details) {
		record(currentActor(), action, entityType, entityId, "SUCCESS", details);
	}

	/** A business event by a specific actor (sign-in, registration: no user is signed in yet). */
	public void record(Actor actor, String action, String entityType, Object entityId, String outcome, String details) {
		HttpServletRequest request = currentRequest();
		AuditLog row = base(actor, action, outcome, request);
		row.entityType = entityType;
		row.entityId = entityId == null ? null : String.valueOf(entityId);
		row.details = cut(details, 1000);
		if (request != null) {
			row.httpMethod = request.getMethod();
			row.path = AuditFilter.safePath(request);
		}
		save(row);
	}

	/** One line per API request, written by AuditFilter. */
	public void http(Actor actor, HttpServletRequest request, int status) {
		boolean denied = status == 401 || status == 403;
		AuditLog row = base(actor, denied ? "ACCESS_DENIED" : "HTTP_REQUEST", denied ? "DENIED" : status >= 400 ? "FAILED" : "SUCCESS", request);
		row.httpMethod = request.getMethod();
		row.path = AuditFilter.safePath(request);
		row.httpStatus = status;
		save(row);
	}

	private AuditLog base(Actor actor, String action, String outcome, HttpServletRequest request) {
		AuditLog row = new AuditLog();
		row.action = action;
		row.outcome = outcome;
		if (actor != null) {
			row.userId = actor.id();
			row.userEmail = cut(actor.email(), 190);
			row.userRole = actor.role();
		}
		if (request != null) {
			row.ipAddress = cut(request.getRemoteAddr(), 64);
			row.userAgent = cut(request.getHeader("User-Agent"), 300);
		}
		return row;
	}

	private void save(AuditLog row) {
		executor.execute(() -> {
			try {
				row.location = cut(geo.lookup(row.ipAddress), 200);
				repository.save(row);
			} catch (Exception e) {
				// Auditing must never break the request it describes, but a gap must be visible.
				log.error("Could not write audit entry {} for {}", row.action, row.userEmail, e);
			}
		});
	}

	private static Actor currentActor() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		return auth != null && auth.getPrincipal() instanceof AuthUser u ? Actor.of(u) : null;
	}

	private static HttpServletRequest currentRequest() {
		RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
		return attrs instanceof ServletRequestAttributes s ? s.getRequest() : null;
	}

	private static String cut(String value, int max) {
		return value == null || value.length() <= max ? value : value.substring(0, max);
	}
}
