package com.bultan.bultan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

class ContentTests extends ApiTestBase {

	@Test
	void seededContentIsServedPubliclyInTheShapeTheFrontendExpects() throws Exception {
		mvc.perform(get("/content/home")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.heroPhoto.url").value("/images/home-hero.jpg"))
				.andExpect(jsonPath("$.data.values", hasSize(3))).andExpect(jsonPath("$.data.values[0].text").value("Practical solutions"))
				.andExpect(jsonPath("$.data.values[0].active").value(true)).andExpect(jsonPath("$.data.updatedAt").exists());
		mvc.perform(get("/content/about")).andExpect(jsonPath("$.data.values", hasSize(3)));
		mvc.perform(get("/content/services")).andExpect(jsonPath("$.data", hasSize(6))).andExpect(jsonPath("$.data[0].id").value("carpentry"));
		mvc.perform(get("/content/banners")).andExpect(jsonPath("$.data", hasSize(5))).andExpect(jsonPath("$.data[0].pageName").value("About Us"));
		mvc.perform(get("/content/projects")).andExpect(jsonPath("$.data", hasSize(6))).andExpect(jsonPath("$.data[0].title").value("Ceiling Repair"));
		mvc.perform(get("/content/business")).andExpect(jsonPath("$.data.phone").exists());
		mvc.perform(get("/content/enquiry-band")).andExpect(jsonPath("$.data.heading").exists());
		mvc.perform(get("/content/gallery-note")).andExpect(jsonPath("$.data.text").exists());
	}

	@Test
	void adminEditsHomeContentAndThePublicSiteSeesIt() throws Exception {
		MockHttpSession admin = admin();
		mvc.perform(patchJson("/content/home", admin,
				"{\"heroLede\":\"A new line\",\"heroPhoto\":{\"url\":\"https://cdn.example.com/new.jpg\",\"alt\":\"\"},\"values\":[{\"text\":\"One\"},{\"text\":\"Two\"},{\"text\":\"Three\",\"active\":true}]}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.heroLede").value("A new line"));
		mvc.perform(get("/content/home")).andExpect(jsonPath("$.data.heroLede").value("A new line"))
				.andExpect(jsonPath("$.data.heroPhoto.url").value("https://cdn.example.com/new.jpg"))
				.andExpect(jsonPath("$.data.values[2].text").value("Three"))
				// fields not in the patch are untouched
				.andExpect(jsonPath("$.data.aboutText").exists());
		assertThat(auditCount("CONTENT_UPDATED")).isEqualTo(1);
	}

	@Test
	void badContentIsRejectedWithPlainMessagesAndNothingIsSaved() throws Exception {
		MockHttpSession admin = admin();
		mvc.perform(patchJson("/content/home", admin, "{\"heroLede\":\"\"}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
		mvc.perform(patchJson("/content/home", admin, "{\"heroLede\":\"" + "x".repeat(301) + "\"}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/content/home", admin, "{\"values\":[\"only one\"]}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/content/home", admin, "{\"heroPhoto\":{\"url\":\"javascript:alert(1)\",\"alt\":\"\"}}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/content/home", admin, "{\"heroPhoto\":{\"url\":\"//evil.example/x.jpg\",\"alt\":\"\"}}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/content/home", admin, "{\"nope\":1}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/content/business", admin, "{\"email\":\"not-an-email\"}")).andExpect(status().isBadRequest());
		mvc.perform(get("/content/home")).andExpect(jsonPath("$.data.heroLede").value("Carpentry, repairs and reliable property maintenance for homes across Perth."));
	}

	@Test
	void aboutServicesBannersBandBusinessAndNoteAreEditable() throws Exception {
		MockHttpSession admin = admin();
		mvc.perform(patchJson("/content/about", admin, "{\"intro\":\"Hello\",\"values\":[{\"title\":\"A\",\"text\":\"a\"},{\"title\":\"B\",\"text\":\"b\"},{\"title\":\"C\",\"text\":\"c\"}]}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.values[1].title").value("B"));
		mvc.perform(patchJson("/content/services/roofing", admin, "{\"name\":\"Roofing Plus\",\"id\":\"ignored\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value("roofing")).andExpect(jsonPath("$.data.name").value("Roofing Plus"));
		mvc.perform(patchJson("/content/services/unknown", admin, "{\"name\":\"X\"}")).andExpect(status().isNotFound());
		mvc.perform(patchJson("/content/banners/contact", admin, "{\"lede\":\"Call us\",\"pageName\":\"ignored\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.page").value("contact")).andExpect(jsonPath("$.data.pageName").value("Contact Us"));
		mvc.perform(patchJson("/content/enquiry-band", admin, "{\"heading\":\"Start now\"}")).andExpect(status().isOk());
		mvc.perform(patchJson("/content/business", admin, "{\"phone\":\"0400 111 222\",\"email\":\"hi@builtan.com.au\"}")).andExpect(status().isOk());
		mvc.perform(json(put("/content/gallery-note"), admin, "{\"text\":\"\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.text").value(""));
		mvc.perform(get("/content/business")).andExpect(jsonPath("$.data.phone").value("0400 111 222"));
	}

	@Test
	void projectsCanBeCreatedEditedAndDeletedNewestFirst() throws Exception {
		MockHttpSession admin = admin();
		String created = body(mvc.perform(postJson("/content/projects", admin,
				"{\"title\":\"Deck Build\",\"category\":\"Carpentry & Repairs\",\"photo\":{\"url\":\"/images/about.jpg\",\"alt\":\"A deck\"}}"))
				.andExpect(status().isCreated()).andReturn());
		String id = read(created, "$.data.id");
		mvc.perform(get("/content/projects")).andExpect(jsonPath("$.data", hasSize(7))).andExpect(jsonPath("$.data[0].title").value("Deck Build"));

		mvc.perform(patchJson("/content/projects/" + id, admin, "{\"title\":\"Deck Rebuild\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("Deck Rebuild"));
		mvc.perform(patchJson("/content/projects/" + id, admin, "{\"category\":\"Not a service\"}")).andExpect(status().isBadRequest());
		mvc.perform(postJson("/content/projects", admin, "{\"title\":\"No photo\",\"category\":\"Carpentry & Repairs\"}")).andExpect(status().isBadRequest());

		mvc.perform(delete("/content/projects/" + id).session(admin)).andExpect(status().isNoContent());
		mvc.perform(delete("/content/projects/" + id).session(admin)).andExpect(status().isNotFound());
		mvc.perform(get("/content/projects")).andExpect(jsonPath("$.data", hasSize(6)));
		assertThat(auditCount("PROJECT_CREATED")).isEqualTo(1);
		assertThat(auditCount("PROJECT_DELETED")).isEqualTo(1);
	}

	private static String values(int n, int inactiveFrom) {
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < n; i++) sb.append(i == 0 ? "" : ",").append("{\"text\":\"Value ").append(i + 1).append("\",\"active\":").append(i < inactiveFrom).append("}");
		return sb.append("]").toString();
	}

	@Test
	void valuesCanGrowBeSwitchedOffAndOnlyAdminsSeeTheSwitchedOffOnes() throws Exception {
		MockHttpSession admin = admin();
		// 8 values, the last 3 switched off
		mvc.perform(patchJson("/content/home", admin, "{\"values\":" + values(8, 5) + "}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.values", hasSize(8)));
		mvc.perform(get("/content/home")).andExpect(jsonPath("$.data.values", hasSize(5)));
		mvc.perform(get("/content/home?includeInactive=true")).andExpect(status().isForbidden());
		mvc.perform(get("/content/home?includeInactive=true").session(registerClient("v@example.com", "1"))).andExpect(status().isForbidden());
		mvc.perform(get("/content/home?includeInactive=true").session(admin)).andExpect(jsonPath("$.data.values", hasSize(8)));

		mvc.perform(patchJson("/content/about", admin, "{\"values\":[{\"title\":\"A\",\"text\":\"a\",\"active\":false},{\"title\":\"B\",\"text\":\"b\"}]}")).andExpect(status().isOk());
		mvc.perform(get("/content/about")).andExpect(jsonPath("$.data.values", hasSize(1))).andExpect(jsonPath("$.data.values[0].title").value("B"));
		mvc.perform(get("/content/about?includeInactive=true").session(admin)).andExpect(jsonPath("$.data.values", hasSize(2)));

		// permanent removal = leave it out of the list; an empty list is allowed
		mvc.perform(patchJson("/content/about", admin, "{\"values\":[]}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.values", hasSize(0)));
		mvc.perform(patchJson("/content/home", admin, "{\"values\":" + values(51, 51) + "}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/content/home", admin, "{\"values\":[{\"text\":\"\"}]}")).andExpect(status().isBadRequest());
		mvc.perform(patchJson("/content/home", admin, "{\"values\":[{\"text\":\"x\",\"active\":\"yes\"}]}")).andExpect(status().isBadRequest());
	}

	@Test
	void servicesCanBeAddedSwitchedOffAndPermanentlyDeleted() throws Exception {
		MockHttpSession admin = admin();
		String shed = "{\"name\":\"Garden Sheds!\",\"short\":\"garden sheds\",\"text\":\"Sheds built to last.\",\"photo\":{\"url\":\"/images/paving.jpg\",\"alt\":\"\"}}";
		mvc.perform(postJson("/content/services", admin, shed)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.id").value("garden-sheds")).andExpect(jsonPath("$.data.active").value(true));
		mvc.perform(postJson("/content/services", admin, shed)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.id").value("garden-sheds-2"));
		mvc.perform(get("/content/services")).andExpect(jsonPath("$.data", hasSize(8))).andExpect(jsonPath("$.data[7].id").value("garden-sheds-2"));

		mvc.perform(patchJson("/content/services/garden-sheds", admin, "{\"active\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));
		mvc.perform(get("/content/services")).andExpect(jsonPath("$.data", hasSize(7)));
		mvc.perform(get("/content/services?includeInactive=true")).andExpect(status().isForbidden());
		mvc.perform(get("/content/services?includeInactive=true").session(admin)).andExpect(jsonPath("$.data", hasSize(8)));
		mvc.perform(patchJson("/content/services/garden-sheds", admin, "{\"active\":true}")).andExpect(status().isOk());
		mvc.perform(get("/content/services")).andExpect(jsonPath("$.data", hasSize(8)));

		mvc.perform(delete("/content/services/garden-sheds").session(admin)).andExpect(status().isNoContent());
		mvc.perform(delete("/content/services/garden-sheds").session(admin)).andExpect(status().isNotFound());
		mvc.perform(patchJson("/content/services/garden-sheds", admin, "{\"name\":\"x\"}")).andExpect(status().isNotFound());
		mvc.perform(delete("/content/services/carpentry").session(admin)).andExpect(status().isNoContent());
		mvc.perform(get("/content/services?includeInactive=true").session(admin)).andExpect(jsonPath("$.data", hasSize(6)));

		mvc.perform(postJson("/content/services", admin, "{\"name\":\"Only a name\"}")).andExpect(status().isBadRequest());
		mvc.perform(post("/content/services").contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(shed)).andExpect(status().isUnauthorized());
		mvc.perform(postJson("/content/services", registerClient("s@example.com", "1"), shed)).andExpect(status().isForbidden());
		mvc.perform(delete("/content/services/roofing")).andExpect(status().isUnauthorized());
		assertThat(auditCount("SERVICE_CREATED")).isEqualTo(2);
		assertThat(auditCount("SERVICE_DELETED")).isEqualTo(2);
	}

	@Test
	void projectsAndTheEnquiryBandCanBeSwitchedOff() throws Exception {
		MockHttpSession admin = admin();
		String id = read(body(mvc.perform(get("/content/projects")).andReturn()), "$.data[0].id");
		mvc.perform(patchJson("/content/projects/" + id, admin, "{\"active\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));
		mvc.perform(get("/content/projects")).andExpect(jsonPath("$.data", hasSize(5)));
		mvc.perform(get("/content/projects?includeInactive=true").session(admin)).andExpect(jsonPath("$.data", hasSize(6)));
		mvc.perform(get("/content/projects?includeInactive=true")).andExpect(status().isForbidden());

		mvc.perform(patchJson("/content/enquiry-band", admin, "{\"active\":false}")).andExpect(status().isOk());
		mvc.perform(get("/content/enquiry-band")).andExpect(jsonPath("$.data.active").value(false));
		mvc.perform(patchJson("/content/enquiry-band", admin, "{\"active\":\"no\"}")).andExpect(status().isBadRequest());
	}
}
