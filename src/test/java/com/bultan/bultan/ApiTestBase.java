package com.bultan.bultan;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.bultan.bultan.mail.MailService;
import com.jayway.jsonpath.JsonPath;

/** Runs against a real PostgreSQL database ("bultan_test"), rebuilt from the Flyway migrations before every test. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class ApiTestBase {
	static final String ADMIN_EMAIL = "admin@builtan.com.au";
	static final String ADMIN_PASSWORD = "Admin-Test-Pass-1";
	static final String PW = "Correct-Horse-9";

	@Autowired MockMvc mvc;
	@Autowired Flyway flyway;
	@Autowired JdbcTemplate jdbc;
	@Autowired PasswordEncoder encoder;
	@MockitoBean MailService mail;

	@BeforeEach
	void freshDatabase() {
		flyway.clean();
		flyway.migrate();
		jdbc.update("update app_user set password_hash = ?, must_change_password = false where email = ?", encoder.encode(ADMIN_PASSWORD), ADMIN_EMAIL);
		reset(mail);
		when(mail.sendStaffPassword(any(), any(), any(), anyBoolean())).thenReturn(true);
	}

	// ---- helpers ---------------------------------------------------------------------------------

	MockHttpSession signIn(String email, String password) throws Exception {
		MvcResult r = mvc.perform(post("/auth/sign-in").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\",\"rememberMe\":false}"))
				.andExpect(status().isOk()).andReturn();
		return (MockHttpSession) r.getRequest().getSession(false);
	}

	MockHttpSession admin() throws Exception { return signIn(ADMIN_EMAIL, ADMIN_PASSWORD); }

	/** Registers a client and returns the signed-in session. */
	MockHttpSession registerClient(String email, String phone) throws Exception {
		MvcResult r = mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Client One\",\"email\":\"" + email + "\",\"phone\":\"" + phone + "\",\"password\":\"" + PW + "\"}"))
				.andExpect(status().isCreated()).andReturn();
		return (MockHttpSession) r.getRequest().getSession(false);
	}

	/** Admin adds a staff member; returns the temporary password the (mocked) email would have carried. */
	String createStaff(MockHttpSession admin, String email) throws Exception {
		mvc.perform(post("/admin/users/staff").session(admin).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Staff One\",\"email\":\"" + email + "\",\"phone\":\"0400 000 000\"}"))
				.andExpect(status().isCreated());
		ArgumentCaptor<String> temp = ArgumentCaptor.forClass(String.class);
		verify(mail).sendStaffPassword(eq(email), any(), temp.capture(), eq(false));
		return temp.getValue();
	}

	MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, MockHttpSession s, String body) {
		return b.session(s).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	MockHttpServletRequestBuilder patchJson(String url, MockHttpSession s, String body) { return json(patch(url), s, body); }
	MockHttpServletRequestBuilder postJson(String url, MockHttpSession s, String body) { return json(post(url), s, body); }

	String body(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }

	<T> T read(String json, String path) { return JsonPath.read(json, path); }

	long auditCount(String action) {
		Long n = jdbc.queryForObject("select count(*) from audit_log where action = ?", Long.class, action);
		return n == null ? 0 : n;
	}

	MvcResult getAs(MockHttpSession s, String url) throws Exception { return mvc.perform(get(url).session(s)).andReturn(); }
}
