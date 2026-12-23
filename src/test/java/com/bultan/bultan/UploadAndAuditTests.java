package com.bultan.bultan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;

class UploadAndAuditTests extends ApiTestBase {
	// A real 1x1 PNG.
	static final byte[] PNG = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==");

	private MvcResult sign(MockHttpSession s, String type, long size, String purpose) throws Exception {
		return mvc.perform(postJson("/uploads", s, "{\"contentType\":\"" + type + "\",\"sizeBytes\":" + size + ",\"purpose\":\"" + purpose + "\"}")).andReturn();
	}

	private String path(String url) { return URI.create(url).getPath(); }

	@Test
	void adminUploadsAPhotoAndItIsServedFromItsPublicUrl() throws Exception {
		MockHttpSession admin = admin();
		MvcResult signed = sign(admin, "image/png", PNG.length, "hero");
		assertThat(signed.getResponse().getStatus()).isEqualTo(200);
		String json = body(signed);
		String uploadPath = path(read(json, "$.data.url"));
		String publicPath = path(read(json, "$.data.publicUrl"));

		// No session cookie on the upload itself: the signed URL is the authorisation.
		mvc.perform(multipart(uploadPath).file(new MockMultipartFile("file", "photo.png", "image/png", PNG))).andExpect(status().isNoContent());
		mvc.perform(get(publicPath)).andExpect(status().isOk()).andExpect(content().contentType("image/png")).andExpect(content().bytes(PNG));
		// single use
		mvc.perform(multipart(uploadPath).file(new MockMultipartFile("file", "photo.png", "image/png", PNG))).andExpect(status().isConflict());
		assertThat(auditCount("PHOTO_UPLOADED")).isEqualTo(1);
	}

	@Test
	void uploadsAreCheckedForRealImageContentTokensAndSize() throws Exception {
		MockHttpSession admin = admin();
		String uploadPath = path(read(body(sign(admin, "image/png", 5000, "hero")), "$.data.url"));
		mvc.perform(multipart(uploadPath).file(new MockMultipartFile("file", "evil.png", "image/png", "<script>alert(1)</script>".getBytes()))).andExpect(status().isBadRequest());
		mvc.perform(multipart(uploadPath + "x").file(new MockMultipartFile("file", "p.png", "image/png", PNG))).andExpect(status().isForbidden());
		mvc.perform(multipart("/uploads/garbage").file(new MockMultipartFile("file", "p.png", "image/png", PNG))).andExpect(status().isForbidden());

		assertThat(sign(admin, "image/gif", 100, "hero").getResponse().getStatus()).isEqualTo(400);
		assertThat(sign(admin, "image/png", 9L * 1024 * 1024, "hero").getResponse().getStatus()).isEqualTo(400);
		assertThat(sign(admin, "image/png", 100, "unknown-purpose").getResponse().getStatus()).isEqualTo(400);
		mvc.perform(get("/files/../../etc/passwd")).andExpect(status().is4xxClientError());
		mvc.perform(get("/files/not-a-real-file.png")).andExpect(status().isNotFound());
	}

	@Test
	void clientsMayOnlyUploadTheirOwnProfilePhoto() throws Exception {
		MockHttpSession client = registerClient("photo@example.com", "1");
		assertThat(sign(client, "image/png", PNG.length, "hero").getResponse().getStatus()).isEqualTo(403);
		assertThat(sign(client, "image/png", PNG.length, "profile").getResponse().getStatus()).isEqualTo(200);
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/uploads")
				.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
				.content("{\"contentType\":\"image/png\",\"sizeBytes\":10,\"purpose\":\"profile\"}")).andExpect(status().isUnauthorized());
	}

	@Test
	void everyActionIsAuditedWithWhoIpAndLocation() throws Exception {
		MockHttpSession admin = admin();
		createStaff(admin, "audit@example.com");
		mvc.perform(patchJson("/content/home", admin, "{\"heroLede\":\"Audited\"}")).andExpect(status().isOk());
		mvc.perform(get("/admin/users").session(registerClient("c2@example.com", "1")));

		List<Map<String, Object>> rows = jdbc.queryForList("select * from audit_log order by id");
		assertThat(rows).isNotEmpty().allSatisfy(r -> {
			assertThat(r.get("ip_address")).isNotNull();
			assertThat(r.get("location")).isEqualTo("Local network");
			assertThat(r.get("occurred_at")).isNotNull();
		});
		assertThat(jdbc.queryForObject("select count(*) from audit_log where action='LOGIN_SUCCESS' and user_email = ?", Long.class, ADMIN_EMAIL)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from audit_log where action='STAFF_CREATED' and user_email = ? and user_role = 'ADMIN'", Long.class, ADMIN_EMAIL)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from audit_log where action='HTTP_REQUEST' and http_method='PATCH' and path='/content/home' and http_status=200", Long.class)).isEqualTo(1);
		// A client probing an admin URL is recorded as denied, with who it was.
		assertThat(jdbc.queryForObject("select count(*) from audit_log where action='ACCESS_DENIED' and user_email='c2@example.com' and http_status=403", Long.class)).isEqualTo(1);
	}

	@Test
	void auditTrailIsAdminOnlyFilterableAndCannotBeEditedOrDeleted() throws Exception {
		MockHttpSession admin = admin();
		MockHttpSession client = registerClient("c3@example.com", "1");
		mvc.perform(get("/admin/audit-logs").session(client)).andExpect(status().isForbidden());
		mvc.perform(get("/admin/audit-logs?action=REGISTER").session(admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].action").value("REGISTER")).andExpect(jsonPath("$.data[0].userEmail").value("c3@example.com"))
				.andExpect(jsonPath("$.data[0].location").value("Local network")).andExpect(jsonPath("$.total").value(1));

		assertThatThrownBy(() -> jdbc.update("update audit_log set action = 'TAMPERED'")).hasMessageContaining("append-only");
		assertThatThrownBy(() -> jdbc.update("delete from audit_log")).hasMessageContaining("append-only");
	}
}
