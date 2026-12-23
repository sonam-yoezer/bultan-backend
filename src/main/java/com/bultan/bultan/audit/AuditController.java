package com.bultan.bultan.audit;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.bultan.bultan.common.Data;

/** Admin-only view of the audit trail (the whole /admin path is restricted to ADMIN in SecurityConfig). */
@RestController
@RequestMapping("/admin/audit-logs")
public class AuditController {
	private final AuditRepository repository;

	public AuditController(AuditRepository repository) {
		this.repository = repository;
	}

	@GetMapping
	public Map<String, Object> list(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "50") int size,
			@RequestParam(required = false) Long userId,
			@RequestParam(required = false) String action) {
		Specification<AuditLog> spec = (root, query, cb) -> cb.conjunction();
		if (userId != null) spec = spec.and((r, q, cb) -> cb.equal(r.get("userId"), userId));
		if (action != null && !action.isBlank()) spec = spec.and((r, q, cb) -> cb.equal(r.get("action"), action.trim()));

		Page<AuditLog> result = repository.findAll(spec,
				PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 200), Sort.by(Sort.Direction.DESC, "occurredAt", "id")));

		Map<String, Object> body = new LinkedHashMap<>();
		body.put("data", result.getContent().stream().map(AuditController::view).toList());
		body.put("page", result.getNumber());
		body.put("totalPages", result.getTotalPages());
		body.put("total", result.getTotalElements());
		return body;
	}

	private static Map<String, Object> view(AuditLog a) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", a.id);
		m.put("occurredAt", Instant.from(a.occurredAt).toString());
		m.put("userId", a.userId);
		m.put("userEmail", a.userEmail);
		m.put("userRole", a.userRole == null ? null : a.userRole.toLowerCase());
		m.put("action", a.action);
		m.put("entityType", a.entityType);
		m.put("entityId", a.entityId);
		m.put("outcome", a.outcome);
		m.put("details", a.details);
		m.put("method", a.httpMethod);
		m.put("path", a.path);
		m.put("status", a.httpStatus);
		m.put("ipAddress", a.ipAddress);
		m.put("location", a.location);
		m.put("userAgent", a.userAgent);
		return m;
	}
}
