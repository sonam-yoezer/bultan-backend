package com.bultan.bultan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

class UserManagementTests extends ApiTestBase {

	@Test
	void adminAddsStaffWhoMustChangeTheTemporaryPasswordBeforeAnythingElse() throws Exception {
		MockHttpSession admin = admin();
		String temp = createStaff(admin, "staff@example.com");

		// The temporary password goes only to the mailbox, never back in the API response.
		mvc.perform(get("/admin/users?role=staff").session(admin)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].email").value("staff@example.com"))
				.andExpect(jsonPath("$.data[0].mustChangePassword").value(true));
		assertThat(body(getAs(admin, "/admin/users"))).doesNotContain(temp);

		MockHttpSession staff = signIn("staff@example.com", temp);
		mvc.perform(get("/auth/session").session(staff)).andExpect(jsonPath("$.data.mustChangePassword").value(true))
				.andExpect(jsonPath("$.data.user.role").value("staff"));
		mvc.perform(get("/staff/clients").session(staff)).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));

		mvc.perform(postJson("/auth/change-password", staff, "{\"currentPassword\":\"" + temp + "\",\"newPassword\":\"My-Own-Password-7\"}")).andExpect(status().isNoContent());
		mvc.perform(get("/staff/clients").session(staff)).andExpect(status().isOk());
		assertThat(auditCount("STAFF_CREATED")).isEqualTo(1);
	}

	@Test
	void staffCannotUseAdminFunctions() throws Exception {
		MockHttpSession admin = admin();
		String temp = createStaff(admin, "s2@example.com");
		MockHttpSession staff = signIn("s2@example.com", temp);
		mvc.perform(postJson("/auth/change-password", staff, "{\"currentPassword\":\"" + temp + "\",\"newPassword\":\"My-Own-Password-7\"}")).andExpect(status().isNoContent());

		mvc.perform(get("/admin/users").session(staff)).andExpect(status().isForbidden());
		mvc.perform(get("/admin/audit-logs").session(staff)).andExpect(status().isForbidden());
		mvc.perform(patchJson("/content/home", staff, "{\"heroLede\":\"hacked\"}")).andExpect(status().isForbidden());
	}

	@Test
	void clientsCannotReachAdminOrStaffAreas() throws Exception {
		MockHttpSession client = registerClient("c@example.com", "0411");
		mvc.perform(get("/admin/users").session(client)).andExpect(status().isForbidden());
		mvc.perform(get("/staff/clients").session(client)).andExpect(status().isForbidden());
		mvc.perform(postJson("/admin/users/staff", client, "{\"name\":\"X\",\"email\":\"x@example.com\"}")).andExpect(status().isForbidden());
		mvc.perform(patchJson("/content/home", client, "{\"heroLede\":\"hacked\"}")).andExpect(status().isForbidden());
	}

	@Test
	void adminCanEditStaffButNeverClients() throws Exception {
		MockHttpSession admin = admin();
		createStaff(admin, "edit@example.com");
		registerClient("locked-profile@example.com", "0411");
		long staffId = jdbc.queryForObject("select id from app_user where email='edit@example.com'", Long.class);
		long clientId = jdbc.queryForObject("select id from app_user where email='locked-profile@example.com'", Long.class);

		mvc.perform(patchJson("/admin/users/" + staffId, admin, "{\"name\":\"Renamed Staff\",\"phone\":\"0455 555 555\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("Renamed Staff"))
				.andExpect(jsonPath("$.data.phone").value("0455 555 555"));

		mvc.perform(patchJson("/admin/users/" + clientId, admin, "{\"name\":\"Changed by admin\"}"))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.message", containsString("Client details")));
		mvc.perform(post("/admin/users/" + clientId + "/reset-password").session(admin)).andExpect(status().isForbidden());
		assertThat(jdbc.queryForObject("select name from app_user where id = ?", String.class, clientId)).isEqualTo("Client One");

		mvc.perform(patchJson("/admin/users/1", admin, "{\"name\":\"Hijack\"}")).andExpect(status().isForbidden());
		assertThat(auditCount("USER_UPDATED")).isEqualTo(1);
	}

	@Test
	void staffEmailMustStayUnique() throws Exception {
		MockHttpSession admin = admin();
		createStaff(admin, "one@example.com");
		mvc.perform(postJson("/admin/users/staff", admin, "{\"name\":\"Two\",\"email\":\"ONE@example.com\"}")).andExpect(status().isConflict());
		mvc.perform(postJson("/admin/users/staff", admin, "{\"name\":\"Two\",\"email\":\"" + ADMIN_EMAIL + "\"}")).andExpect(status().isConflict());
		mvc.perform(postJson("/admin/users/staff", admin, "{\"name\":\"\",\"email\":\"bad\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void resetPasswordEmailsANewTemporaryPasswordAndForcesAChange() throws Exception {
		MockHttpSession admin = admin();
		String first = createStaff(admin, "reset@example.com");
		long id = jdbc.queryForObject("select id from app_user where email='reset@example.com'", Long.class);

		mvc.perform(post("/admin/users/" + id + "/reset-password").session(admin)).andExpect(status().isOk()).andExpect(jsonPath("$.data.emailSent").value(true));
		verify(mail).sendStaffPassword(eq("reset@example.com"), any(), any(), eq(true));

		mvc.perform(post("/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"reset@example.com\",\"password\":\"" + first + "\"}")).andExpect(status().isUnauthorized());
		assertThat(auditCount("PASSWORD_RESET")).isEqualTo(1);
	}

	@Test
	void disablingAnAccountLocksItOutImmediately() throws Exception {
		MockHttpSession admin = admin();
		String temp = createStaff(admin, "off@example.com");
		MockHttpSession staff = signIn("off@example.com", temp);
		long id = jdbc.queryForObject("select id from app_user where email='off@example.com'", Long.class);

		mvc.perform(patchJson("/admin/users/" + id + "/status", admin, "{\"status\":\"disabled\"}")).andExpect(status().isOk());
		mvc.perform(get("/auth/session").session(staff)).andExpect(jsonPath("$.data").doesNotExist());
		mvc.perform(post("/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"off@example.com\",\"password\":\"" + temp + "\"}")).andExpect(status().isForbidden());
		mvc.perform(patchJson("/admin/users/" + id + "/status", admin, "{\"status\":\"active\"}")).andExpect(status().isOk());
		mvc.perform(patchJson("/admin/users/" + id + "/status", admin, "{\"status\":\"banana\"}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/admin/users/1/status", admin, "{\"status\":\"disabled\"}")).andExpect(status().isForbidden());
	}

	@Test
	void clientsManageTheirOwnProfileAndHiddenDetailsAreBlankedForStaff() throws Exception {
		MockHttpSession admin = admin();
		String temp = createStaff(admin, "viewer@example.com");
		MockHttpSession staff = signIn("viewer@example.com", temp);
		mvc.perform(postJson("/auth/change-password", staff, "{\"currentPassword\":\"" + temp + "\",\"newPassword\":\"My-Own-Password-7\"}")).andExpect(status().isNoContent());

		MockHttpSession client = registerClient("private@example.com", "0412 345 678");
		long clientId = jdbc.queryForObject("select id from app_user where email='private@example.com'", Long.class);

		mvc.perform(patchJson("/me", client, "{\"address\":\"1 Hay St, Perth\",\"photoUrl\":\"https://cdn.example.com/me.jpg\",\"hidePhone\":true,\"hideAddress\":true}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.hidePhone").value(true))
				.andExpect(jsonPath("$.data.phone").value("0412 345 678"));

		mvc.perform(get("/staff/clients/" + clientId).session(staff)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.email").value("private@example.com"))
				.andExpect(jsonPath("$.data.phone").doesNotExist())
				.andExpect(jsonPath("$.data.address").doesNotExist())
				.andExpect(jsonPath("$.data.hidePhone").value(true));
		mvc.perform(get("/admin/users/" + clientId).session(admin)).andExpect(jsonPath("$.data.phone").value("0412 345 678"));

		// Unhide: staff see it again.
		mvc.perform(patchJson("/me", client, "{\"hidePhone\":false}")).andExpect(status().isOk());
		mvc.perform(get("/staff/clients/" + clientId).session(staff)).andExpect(jsonPath("$.data.phone").value("0412 345 678"));
		assertThat(auditCount("PROFILE_UPDATED")).isEqualTo(2);
	}

	@Test
	void profileRejectsUnsafePhotoLinksAndCannotChangeRoleOrEmail() throws Exception {
		MockHttpSession client = registerClient("safe@example.com", "1");
		mvc.perform(patchJson("/me", client, "{\"photoUrl\":\"javascript:alert(1)\"}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/me", client, "{\"role\":\"ADMIN\",\"email\":\"other@example.com\",\"name\":\"New Name\"}")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.role").value("client")).andExpect(jsonPath("$.data.email").value("safe@example.com"));
	}
}
