package com.bultan.bultan.audit;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table audit_log. Rows are only ever inserted: a database trigger rejects UPDATE and DELETE. */
@Entity
@Table(name = "audit_log")
public class AuditLog {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	public Long id;

	@Column(name = "occurred_at")
	public OffsetDateTime occurredAt = OffsetDateTime.now();

	@Column(name = "user_id")
	public Long userId;

	@Column(name = "user_email")
	public String userEmail;

	@Column(name = "user_role")
	public String userRole;

	public String action;

	@Column(name = "entity_type")
	public String entityType;

	@Column(name = "entity_id")
	public String entityId;

	public String outcome = "SUCCESS";
	public String details;

	@Column(name = "http_method")
	public String httpMethod;

	public String path;

	@Column(name = "http_status")
	public Integer httpStatus;

	@Column(name = "ip_address")
	public String ipAddress;

	public String location;

	@Column(name = "user_agent")
	public String userAgent;
}
