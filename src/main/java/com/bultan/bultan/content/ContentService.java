package com.bultan.bultan.content;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import com.bultan.bultan.audit.AuditService;
import com.bultan.bultan.common.ApiException;
import com.bultan.bultan.content.ContentValidator.Rule;
import com.bultan.bultan.user.UserEntity;

import static com.bultan.bultan.content.ContentValidator.email;
import static com.bultan.bultan.content.ContentValidator.objectList;
import static com.bultan.bultan.content.ContentValidator.photo;
import static com.bultan.bultan.content.ContentValidator.bool;
import static com.bultan.bultan.content.ContentValidator.text;

/** Reads and edits the website's content blocks (table site_content, one JSONB row per block). */
@Service
public class ContentService {
	static final List<String> BANNER_PAGES = List.of("about", "services", "projects", "contact", "quote");

	static final Map<String, Rule> HOME = Map.of(
			"heroPhoto", photo("Home banner photo"),
			"heroLede", text("Home banner line", 300, true),
			"aboutPhoto", photo("About photo"),
			"aboutText", text("About text", 1000, true),
			"values", objectList("Values", 50, Map.of("text", text("Value", 100, true), "active", bool("Value switch"))));

	static final Map<String, Rule> ABOUT = Map.of(
			"photo", photo("About page photo"),
			"intro", text("First paragraph", 1000, true),
			"focus", text("Second paragraph", 1000, true),
			"values", objectList("Our Values", 50, Map.of("title", text("Value title", 80, true), "text", text("Value text", 300, true), "active", bool("Value switch"))));

	static final Map<String, Rule> SERVICE = Map.of(
			"name", text("Service name", 80, true),
			"short", text("Short name", 80, true),
			"text", text("Service description", 500, true),
			"photo", photo("Service photo"),
			"active", bool("Service switch"));

	static final Map<String, Rule> BANNER = Map.of(
			"photo", photo("Banner photo"),
			"lede", text("Banner line", 300, true));

	static final Map<String, Rule> ENQUIRY = Map.of(
			"heading", text("Heading", 100, true),
			"text", text("Text", 300, true),
			"active", bool("Band switch"));

	static final Map<String, Rule> BUSINESS = Map.of(
			"phone", text("Phone", 40, false),
			"email", email("Email"),
			"location", text("Location", 150, false));

	static final Map<String, Rule> GALLERY_NOTE = Map.of("text", text("Gallery note", 500, false));

	private final JdbcClient jdbc;
	private final ObjectMapper mapper;
	private final AuditService audit;
	private final SiteRefresher refresher;

	public ContentService(JdbcClient jdbc, ObjectMapper mapper, AuditService audit, SiteRefresher refresher) {
		this.refresher = refresher;
		this.jdbc = jdbc;
		this.mapper = mapper;
		this.audit = audit;
	}

	public Map<String, Object> get(String key) {
		return find(key).orElseThrow(() -> ApiException.notFound("That content wasn’t found."));
	}

	public List<Map<String, Object>> getMany(List<String> keys) {
		List<Map<String, Object>> out = new ArrayList<>();
		for (String key : keys) find(key).ifPresent(out::add);
		return out;
	}

	// ---- Services: an ordered, open-ended list (rows "service:<id>") ------------------------------

	public List<Map<String, Object>> services() {
		return jdbc.sql("select data::text as data, updated_at from site_content where content_key like 'service:%' order by sort_order, content_key")
				.query((rs, n) -> {
					Map<String, Object> m = new LinkedHashMap<>(read(rs.getString("data")));
					m.put("updatedAt", Instant.from(rs.getObject("updated_at", OffsetDateTime.class)).toString());
					return m;
				}).list();
	}

	public Map<String, Object> createService(Map<String, Object> input, UserEntity by) {
		Map<String, Object> cleaned = ContentValidator.clean(input, SERVICE, List.of("id"));
		for (String required : List.of("name", "short", "text", "photo")) {
			if (!cleaned.containsKey(required)) throw ApiException.badRequest("Service " + required + " is missing.");
		}
		String base = slug((String) cleaned.get("name"));
		String id = base;
		for (int n = 2; find("service:" + id).isPresent(); n++) id = base + "-" + n;

		Map<String, Object> data = new LinkedHashMap<>();
		data.put("id", id);
		data.putAll(cleaned);
		data.putIfAbsent("active", true);
		jdbc.sql("insert into site_content (content_key, data, sort_order, updated_by) values (:key, cast(:data as jsonb), (select coalesce(max(sort_order), 0) + 1 from site_content where content_key like 'service:%'), :by)")
				.param("key", "service:" + id).param("data", mapper.writeValueAsString(data)).param("by", by == null ? null : by.id).update();
		audit.log("SERVICE_CREATED", "Service", id, "name=" + data.get("name"));
		refresher.refresh();
		return get("service:" + id);
	}

	public void deleteService(String id) {
		int rows = jdbc.sql("delete from site_content where content_key = :key").param("key", "service:" + id).update();
		if (rows == 0) throw ApiException.notFound("That service wasn’t found.");
		audit.log("SERVICE_DELETED", "Service", id, null);
		refresher.refresh();
	}

	static String slug(String name) {
		String s = name.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
		if (s.length() > 40) s = s.substring(0, 40).replaceAll("-+$", "");
		return s.isEmpty() ? "service" : s;
	}

	/** Applies a validated partial update and returns the full block. */
	public Map<String, Object> patch(String key, Map<String, Object> patch, Map<String, Rule> rules, List<String> readOnly, UserEntity by) {
		Map<String, Object> current = get(key);
		current.remove("updatedAt");
		Map<String, Object> cleaned = ContentValidator.clean(patch, rules, readOnly);
		current.putAll(cleaned);
		save(key, current, by);
		audit.log("CONTENT_UPDATED", "Content", key, "Changed: " + String.join(", ", cleaned.keySet()));
		refresher.refresh();
		return get(key);
	}

	private Optional<Map<String, Object>> find(String key) {
		return jdbc.sql("select data::text as data, updated_at from site_content where content_key = :key")
				.param("key", key)
				.query((rs, n) -> {
					Map<String, Object> m = new LinkedHashMap<>(read(rs.getString("data")));
					m.put("updatedAt", Instant.from(rs.getObject("updated_at", OffsetDateTime.class)).toString());
					return m;
				}).optional();
	}

	private void save(String key, Map<String, Object> data, UserEntity by) {
		jdbc.sql("update site_content set data = cast(:data as jsonb), updated_at = now(), updated_by = :by where content_key = :key")
				.param("data", mapper.writeValueAsString(data))
				.param("by", by == null ? null : by.id)
				.param("key", key)
				.update();
	}

	private Map<String, Object> read(String json) {
		return mapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
	}
}
