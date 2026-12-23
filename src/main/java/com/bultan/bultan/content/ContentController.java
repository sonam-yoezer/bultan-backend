package com.bultan.bultan.content;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.bultan.bultan.audit.AuditService;
import com.bultan.bultan.auth.AuthUser;
import com.bultan.bultan.common.ApiException;
import com.bultan.bultan.common.Data;
import com.bultan.bultan.content.ContentValidator.Rule;
import com.bultan.bultan.user.UserEntity;
import com.bultan.bultan.user.UserRepository;

import static com.bultan.bultan.content.ContentValidator.photo;
import static com.bultan.bultan.content.ContentValidator.text;

/** Public GETs feed the website; every write needs an admin (SecurityConfig). Shapes follow INTEGRATION.md. */
@RestController
@RequestMapping("/content")
public class ContentController {
	private static final List<String> NONE = List.of();

	private final ContentService content;
	private final ProjectRepository projects;
	private final UserRepository users;
	private final AuditService audit;
	private final SiteRefresher refresher;

	public ContentController(ContentService content, ProjectRepository projects, UserRepository users, AuditService audit, SiteRefresher refresher) {
		this.refresher = refresher;
		this.content = content;
		this.projects = projects;
		this.users = users;
		this.audit = audit;
	}

	private UserEntity admin() {
		Authentication a = SecurityContextHolder.getContext().getAuthentication();
		return a != null && a.getPrincipal() instanceof AuthUser u ? users.findById(u.id()).orElse(null) : null;
	}

	/** ?includeInactive=true shows switched-off items; only an admin may ask for it. */
	private boolean all(Boolean includeInactive) {
		if (!Boolean.TRUE.equals(includeInactive)) return false;
		Authentication a = SecurityContextHolder.getContext().getAuthentication();
		if (a != null && a.getPrincipal() instanceof AuthUser u && u.role() == com.bultan.bultan.user.Role.ADMIN) return true;
		throw ApiException.forbidden("Only an administrator can see switched-off items.");
	}

	/** Public visitors never see switched-off list items. */
	@SuppressWarnings("unchecked")
	private static Map<String, Object> visible(Map<String, Object> block, boolean all) {
		if (all || !(block.get("values") instanceof List<?> values)) return block;
		Map<String, Object> copy = new LinkedHashMap<>(block);
		copy.put("values", values.stream().filter(v -> !(v instanceof Map<?, ?> m) || !Boolean.FALSE.equals(m.get("active"))).toList());
		return copy;
	}

	// ---- Single blocks ---------------------------------------------------------------------------

	@GetMapping("/home") public Data<Map<String, Object>> home(@RequestParam(required = false) Boolean includeInactive) { return Data.of(visible(content.get("home"), all(includeInactive))); }
	@PatchMapping("/home") public Data<Map<String, Object>> patchHome(@RequestBody Map<String, Object> b) { return Data.of(content.patch("home", b, ContentService.HOME, NONE, admin())); }

	@GetMapping("/about") public Data<Map<String, Object>> about(@RequestParam(required = false) Boolean includeInactive) { return Data.of(visible(content.get("about"), all(includeInactive))); }
	@PatchMapping("/about") public Data<Map<String, Object>> patchAbout(@RequestBody Map<String, Object> b) { return Data.of(content.patch("about", b, ContentService.ABOUT, NONE, admin())); }

	@GetMapping("/enquiry-band") public Data<Map<String, Object>> band() { return Data.of(content.get("enquiry-band")); }
	@PatchMapping("/enquiry-band") public Data<Map<String, Object>> patchBand(@RequestBody Map<String, Object> b) { return Data.of(content.patch("enquiry-band", b, ContentService.ENQUIRY, NONE, admin())); }

	@GetMapping("/business") public Data<Map<String, Object>> business() { return Data.of(content.get("business")); }
	@PatchMapping("/business") public Data<Map<String, Object>> patchBusiness(@RequestBody Map<String, Object> b) { return Data.of(content.patch("business", b, ContentService.BUSINESS, NONE, admin())); }

	@GetMapping("/gallery-note") public Data<Map<String, Object>> note() { return Data.of(content.get("gallery-note")); }
	@PutMapping("/gallery-note")
	public Data<Map<String, Object>> putNote(@RequestBody Map<String, Object> b) {
		if (!b.containsKey("text")) throw ApiException.badRequest("Gallery note is missing.");
		return Data.of(content.patch("gallery-note", b, ContentService.GALLERY_NOTE, NONE, admin()));
	}

	// ---- Services and banners (fixed sets, edited never added) -----------------------------------

	@GetMapping("/services")
	public Data<List<Map<String, Object>>> services(@RequestParam(required = false) Boolean includeInactive) {
		boolean all = all(includeInactive);
		return Data.of(content.services().stream().filter(sv -> all || !Boolean.FALSE.equals(sv.get("active"))).toList());
	}

	@PostMapping("/services")
	@ResponseStatus(HttpStatus.CREATED)
	public Data<Map<String, Object>> createService(@RequestBody Map<String, Object> b) {
		return Data.of(content.createService(b, admin()));
	}

	@PatchMapping("/services/{id}")
	public Data<Map<String, Object>> patchService(@PathVariable String id, @RequestBody Map<String, Object> b) {
		content.get("service:" + id); // 404 if there is no such service
		return Data.of(content.patch("service:" + id, b, ContentService.SERVICE, List.of("id"), admin()));
	}

	@DeleteMapping("/services/{id}")
	public ResponseEntity<Void> deleteService(@PathVariable String id) {
		content.deleteService(id);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/banners")
	public Data<List<Map<String, Object>>> banners() {
		return Data.of(content.getMany(ContentService.BANNER_PAGES.stream().map(p -> "banner:" + p).toList()));
	}

	@PatchMapping("/banners/{page}")
	public Data<Map<String, Object>> patchBanner(@PathVariable String page, @RequestBody Map<String, Object> b) {
		if (!ContentService.BANNER_PAGES.contains(page)) throw ApiException.notFound("That page wasn’t found.");
		return Data.of(content.patch("banner:" + page, b, ContentService.BANNER, List.of("page", "pageName"), admin()));
	}

	// ---- Projects gallery ------------------------------------------------------------------------

	private static final Map<String, Rule> PROJECT_TEXT = Map.of(
			"title", text("Project title", 100, true),
			"photo", photo("Project photo"),
			"active", ContentValidator.bool("Project switch"));

	@GetMapping("/projects")
	public Data<List<Map<String, Object>>> projects(@RequestParam(required = false) Boolean includeInactive) {
		List<ProjectEntity> rows = all(includeInactive) ? projects.newestFirst() : projects.activeNewestFirst();
		return Data.of(rows.stream().map(ContentController::view).toList());
	}

	@PostMapping("/projects")
	@ResponseStatus(HttpStatus.CREATED)
	@SuppressWarnings("unchecked")
	public Data<Map<String, Object>> createProject(@RequestBody Map<String, Object> b) {
		for (String required : List.of("title", "category", "photo")) {
			if (b.get(required) == null) throw ApiException.badRequest("Project " + required + " is missing.");
		}
		ProjectEntity p = new ProjectEntity();
		apply(p, b);
		projects.save(p);
		audit.log("PROJECT_CREATED", "Project", p.id, "title=" + p.title);
		refresher.refresh();
		return Data.of(view(p));
	}

	@PatchMapping("/projects/{id}")
	public Data<Map<String, Object>> updateProject(@PathVariable Long id, @RequestBody Map<String, Object> b) {
		ProjectEntity p = projects.findById(id).orElseThrow(() -> ApiException.notFound("That project wasn’t found."));
		apply(p, b);
		p.updatedAt = OffsetDateTime.now();
		projects.save(p);
		audit.log("PROJECT_UPDATED", "Project", p.id, "Changed: " + String.join(", ", b.keySet()));
		refresher.refresh();
		return Data.of(view(p));
	}

	@DeleteMapping("/projects/{id}")
	public ResponseEntity<Void> deleteProject(@PathVariable Long id) {
		ProjectEntity p = projects.findById(id).orElseThrow(() -> ApiException.notFound("That project wasn’t found."));
		projects.delete(p);
		audit.log("PROJECT_DELETED", "Project", id, "title=" + p.title);
		refresher.refresh();
		return ResponseEntity.noContent().build();
	}

	/** Checks the fields present in `b` and copies them onto the project. */
	@SuppressWarnings("unchecked")
	private void apply(ProjectEntity p, Map<String, Object> b) {
		Map<String, Object> cleaned = ContentValidator.clean(b, PROJECT_TEXT, List.of("id", "createdAt", "category"));
		if (b.containsKey("category")) {
			Object category = b.get("category");
			List<String> names = content.services()
					.stream().map(s -> (String) s.get("name")).toList();
			if (!(category instanceof String c) || !names.contains(c.trim())) {
				throw ApiException.badRequest("Choose one of the service categories.");
			}
			p.category = ((String) category).trim();
		}
		if (cleaned.containsKey("title")) p.title = (String) cleaned.get("title");
		if (cleaned.containsKey("active")) p.active = (Boolean) cleaned.get("active");
		if (cleaned.containsKey("photo")) {
			Map<String, Object> photo = (Map<String, Object>) cleaned.get("photo");
			p.photoUrl = (String) photo.get("url");
			p.photoAlt = (String) photo.get("alt");
		}
	}

	private static Map<String, Object> view(ProjectEntity p) {
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("id", String.valueOf(p.id));
		m.put("title", p.title);
		m.put("category", p.category);
		m.put("photo", Map.of("url", p.photoUrl, "alt", p.photoAlt == null ? "" : p.photoAlt));
		m.put("active", p.active);
		m.put("createdAt", Instant.from(p.createdAt).toString());
		m.put("updatedAt", Instant.from(p.updatedAt).toString());
		return m;
	}
}
