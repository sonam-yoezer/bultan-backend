package com.bultan.bultan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

class AuthTests extends ApiTestBase {

	@Test
	void anonymousVisitorsCanReadContentButNothingElse() throws Exception {
		mvc.perform(get("/content/home")).andExpect(status().isOk()).andExpect(jsonPath("$.data.heroLede").exists());
		mvc.perform(get("/admin/users")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").exists());
		mvc.perform(get("/me")).andExpect(status().isUnauthorized());
		mvc.perform(get("/auth/session")).andExpect(status().isOk()).andExpect(jsonPath("$.data").doesNotExist());
	}

	@Test
	void clientCanRegisterAndIsSignedInAsClient() throws Exception {
		MockHttpSession s = registerClient("client@example.com", "0411 111 111");
		mvc.perform(get("/auth/session").session(s)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.user.role").value("client"))
				.andExpect(jsonPath("$.data.user.email").value("client@example.com"))
				.andExpect(jsonPath("$.data.mustChangePassword").value(false));
		assertThat(auditCount("REGISTER")).isEqualTo(1);
	}

	@Test
	void registrationRejectsDuplicatesAndWeakPasswords() throws Exception {
		registerClient("dup@example.com", "1");
		mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"X\",\"email\":\"DUP@example.com\",\"password\":\"" + PW + "\"}")).andExpect(status().isConflict());
		mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"X\",\"email\":\"weak@example.com\",\"password\":\"short1\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.message", containsString("10 characters")));
		mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"X\",\"email\":\"not-an-email\",\"password\":\"" + PW + "\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void clientsCannotRegisterThemselvesAsStaffOrAdmin() throws Exception {
		mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"X\",\"email\":\"sneaky@example.com\",\"password\":\"" + PW + "\",\"role\":\"ADMIN\"}")).andExpect(status().isCreated());
		assertThat(jdbc.queryForObject("select role from app_user where email = 'sneaky@example.com'", String.class)).isEqualTo("CLIENT");
	}

	@Test
	void wrongPasswordGivesOneGenericMessageAndRepeatedFailuresLockTheAccount() throws Exception {
		registerClient("lock@example.com", "1");
		for (int i = 0; i < 5; i++) {
			mvc.perform(post("/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
					.content("{\"email\":\"lock@example.com\",\"password\":\"Wrong-Pass-123\"}"))
					.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message", containsString("don’t match")));
		}
		mvc.perform(post("/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"lock@example.com\",\"password\":\"" + PW + "\"}")).andExpect(status().isTooManyRequests());
		mvc.perform(post("/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"nobody@example.com\",\"password\":\"Wrong-Pass-123\"}"))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message", containsString("don’t match")));
		assertThat(auditCount("LOGIN_FAILED")).isGreaterThanOrEqualTo(6);
		assertThat(auditCount("ACCOUNT_LOCKED")).isEqualTo(1);
	}

	@Test
	void signOutEndsTheSession() throws Exception {
		MockHttpSession s = admin();
		mvc.perform(get("/admin/users").session(s)).andExpect(status().isOk());
		mvc.perform(post("/auth/sign-out").session(s)).andExpect(status().isNoContent());
		mvc.perform(get("/admin/users").session(s)).andExpect(status().isUnauthorized());
		assertThat(auditCount("LOGOUT")).isEqualTo(1);
	}

	@Test
	void changePasswordNeedsTheCurrentOnesAndAppliesThePolicy() throws Exception {
		MockHttpSession s = registerClient("pw@example.com", "1");
		mvc.perform(postJson("/auth/change-password", s, "{\"currentPassword\":\"nope-nope-1\",\"newPassword\":\"Brand-New-Pass-5\"}")).andExpect(status().isBadRequest());
		mvc.perform(postJson("/auth/change-password", s, "{\"currentPassword\":\"" + PW + "\",\"newPassword\":\"weak\"}")).andExpect(status().isBadRequest());
		mvc.perform(postJson("/auth/change-password", s, "{\"currentPassword\":\"" + PW + "\",\"newPassword\":\"Brand-New-Pass-5\"}")).andExpect(status().isNoContent());
		signIn("pw@example.com", "Brand-New-Pass-5");
		mvc.perform(post("/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"pw@example.com\",\"password\":\"" + PW + "\"}")).andExpect(status().isUnauthorized());
		assertThat(auditCount("PASSWORD_CHANGED")).isEqualTo(1);
	}

	@Test
	void passwordHashesAreNeverReturned() throws Exception {
		MockHttpSession s = admin();
		registerClient("hash@example.com", "1");
		String all = body(getAs(s, "/admin/users"));
		assertThat(all).doesNotContain("passwordHash").doesNotContain("$2");
	}
}
