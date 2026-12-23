package com.bultan.bultan.upload;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.bultan.bultan.audit.AuditService;
import com.bultan.bultan.auth.AuthUser;
import com.bultan.bultan.common.ApiException;
import com.bultan.bultan.common.Data;
import com.bultan.bultan.config.AppProperties;
import com.bultan.bultan.user.Role;
import com.bultan.bultan.user.UserRepository;

/**
 * Photo upload with the same two-step shape as an S3 presigned POST, so the frontend needs no change:
 * 1. POST /uploads  → { url, fields, publicUrl }  (signed, 10-minute, single-use URL)
 * 2. POST url (multipart "file")  → 204, then the photo is served from publicUrl (GET /files/{name}).
 * Swap the storage for S3 later by changing only this class.
 */
@RestController
public class UploadController {
	static final long MAX_BYTES = 8L * 1024 * 1024;
	private static final Map<String, String> EXTENSIONS = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");
	private static final List<String> CONTENT_PURPOSES = List.of("hero", "about", "banner", "service", "project");
	private static final Pattern FILE_NAME = Pattern.compile("^[0-9a-f-]{36}\\.(jpg|png|webp)$");
	private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(10);

	public record UploadRequest(
			@NotBlank(message = "Choose a JPG, PNG or WebP photo.") String contentType,
			@Min(value = 1, message = "That photo is empty.") @Max(value = MAX_BYTES, message = "That photo is over 8 MB. Choose a smaller one.") long sizeBytes,
			@NotBlank String purpose) {}

	private final AppProperties props;
	private final AuditService audit;
	private final UserRepository users;
	private final byte[] secret;
	private final Path dir;

	public UploadController(AppProperties props, AuditService audit, UserRepository users) throws IOException {
		this.props = props;
		this.audit = audit;
		this.users = users;
		String configured = props.upload().tokenSecret();
		if (configured == null || configured.isBlank()) {
			byte[] random = new byte[32];
			new SecureRandom().nextBytes(random); // tokens then stop working after a restart, which is fine for 10 minutes
			this.secret = random;
		} else {
			this.secret = configured.getBytes(StandardCharsets.UTF_8);
		}
		this.dir = Path.of(props.upload().dir()).toAbsolutePath().normalize();
		Files.createDirectories(dir);
	}

	@PostMapping("/uploads")
	public Data<Map<String, Object>> sign(@Valid @RequestBody UploadRequest in) {
		AuthUser me = me();
		String ext = EXTENSIONS.get(in.contentType());
		if (ext == null) throw ApiException.badRequest("Choose a JPG, PNG or WebP photo.");
		boolean profile = in.purpose().equals("profile");
		if (!profile && !CONTENT_PURPOSES.contains(in.purpose())) throw ApiException.badRequest("That photo can’t be uploaded here.");
		if (!profile && me.role() != Role.ADMIN) throw ApiException.forbidden("Only an administrator can upload website photos.");

		String fileName = UUID.randomUUID() + "." + ext;
		long expires = System.currentTimeMillis() + TOKEN_LIFETIME.toMillis();
		String payload = String.join("|", fileName, in.contentType(), String.valueOf(in.sizeBytes()), String.valueOf(expires), String.valueOf(me.id()), in.purpose());
		String token = b64(payload.getBytes(StandardCharsets.UTF_8)) + "." + b64(hmac(payload));

		String base = props.publicBaseUrl().replaceAll("/$", "");
		audit.log("UPLOAD_REQUESTED", "Photo", fileName, "purpose=" + in.purpose() + ", " + in.contentType() + ", " + in.sizeBytes() + " bytes");
		return Data.of(Map.of("url", base + "/uploads/" + token, "fields", Map.of(), "publicUrl", base + "/files/" + fileName));
	}

	/** The signed token in the URL is the authorisation (a browser upload to a presigned URL carries no cookie). */
	@PostMapping("/uploads/{token}")
	public ResponseEntity<Void> receive(@PathVariable String token, @RequestParam("file") MultipartFile file) throws IOException {
		String[] parts = token.split("\\.");
		if (parts.length != 2) throw new ApiException(HttpStatus.FORBIDDEN, "This upload link isn’t valid.");
		String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
		if (!java.security.MessageDigest.isEqual(hmac(payload), Base64.getUrlDecoder().decode(parts[1]))) {
			throw new ApiException(HttpStatus.FORBIDDEN, "This upload link isn’t valid.");
		}
		String[] f = payload.split("\\|");
		String fileName = f[0], contentType = f[1], purpose = f[5];
		long declared = Long.parseLong(f[2]), expires = Long.parseLong(f[3]), userId = Long.parseLong(f[4]);
		if (System.currentTimeMillis() > expires) throw new ApiException(HttpStatus.FORBIDDEN, "This upload link has expired. Try again.");
		if (file.getSize() > MAX_BYTES || file.getSize() > declared) throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "That photo is over 8 MB. Choose a smaller one.");

		byte[] head;
		try (InputStream in = file.getInputStream()) {
			head = in.readNBytes(12);
		}
		if (!looksLike(contentType, head)) throw ApiException.badRequest("That file isn’t a real " + contentType.substring(6).toUpperCase() + " photo.");

		Path target = dir.resolve(fileName).normalize();
		if (!target.startsWith(dir)) throw ApiException.badRequest("That upload isn’t valid.");
		if (Files.exists(target)) throw ApiException.conflict("This upload link was already used.");
		try (InputStream in = file.getInputStream()) {
			Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
		}

		AuditService.Actor actor = users.findById(userId).map(u -> new AuditService.Actor(u.id, u.email, u.role.name())).orElse(null);
		audit.record(actor, "PHOTO_UPLOADED", "Photo", fileName, "SUCCESS", "purpose=" + purpose + ", " + file.getSize() + " bytes");
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/files/{name}")
	public ResponseEntity<Resource> serve(@PathVariable String name) {
		if (!FILE_NAME.matcher(name).matches()) throw ApiException.notFound("Not found.");
		Path file = dir.resolve(name).normalize();
		if (!file.startsWith(dir) || !Files.isRegularFile(file)) throw ApiException.notFound("Not found.");
		MediaType type = name.endsWith(".png") ? MediaType.IMAGE_PNG : name.endsWith(".webp") ? MediaType.parseMediaType("image/webp") : MediaType.IMAGE_JPEG;
		return ResponseEntity.ok().contentType(type).cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic().immutable())
				.body(new FileSystemResource(file));
	}

	private static boolean looksLike(String contentType, byte[] h) {
		if (h.length < 12) return false;
		return switch (contentType) {
			case "image/jpeg" -> (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
			case "image/png" -> (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G';
			case "image/webp" -> h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P';
			default -> false;
		};
	}

	private byte[] hmac(String payload) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static String b64(byte[] bytes) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private static AuthUser me() {
		Authentication a = SecurityContextHolder.getContext().getAuthentication();
		if (a != null && a.getPrincipal() instanceof AuthUser u) return u;
		throw new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in to continue.");
	}
}
