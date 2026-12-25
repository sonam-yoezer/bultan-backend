package com.bultan.bultan;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

class SwaggerTests {

	@Nested
	@TestPropertySource(properties = "SWAGGER_ENABLED=false") // beats a local config/ file
	class Off extends ApiTestBase {
		@Test
		void docsAreHiddenByDefault() throws Exception {
			mvc.perform(get("/v3/api-docs")).andExpect(status().isUnauthorized());
		}
	}

	@Nested
	@TestPropertySource(properties = "SWAGGER_ENABLED=true")
	class On extends ApiTestBase {
		@Test
		void docsArePublicWhenSwitchedOn() throws Exception {
			mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andExpect(jsonPath("$.paths['/auth/sign-in']").exists());
			mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
			mvc.perform(get("/admin/users")).andExpect(status().isUnauthorized());
		}
	}
}
