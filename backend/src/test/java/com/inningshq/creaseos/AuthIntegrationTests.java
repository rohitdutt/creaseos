package com.inningshq.creaseos;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.inningshq.creaseos.support.ApiTestSupport;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthIntegrationTests {

	@Autowired
	MockMvc mvc;

	@Test
	void registerLoginMeRefreshFlow() throws Exception {
		ApiTestSupport api = new ApiTestSupport(mvc);
		String phone = ApiTestSupport.randomPhone();
		String reg = "{\"phone\":\"" + phone + "\",\"email\":\"A" + System.nanoTime() + "@Example.com\","
				+ "\"password\":\"" + ApiTestSupport.PASSWORD + "\",\"fullName\":\"Asha Verma\"}";
		mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(reg))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.phone").value(phone));
		// duplicate phone
		mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(reg))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("ACCOUNT_EXISTS"));

		String login = "{\"identifier\":\"" + phone + "\",\"password\":\"" + ApiTestSupport.PASSWORD + "\"}";
		String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(login))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String access = JsonPath.read(body, "$.data.accessToken");
		String refresh = JsonPath.read(body, "$.data.refreshToken");

		mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + access)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.user.fullName").value("Asha Verma"));

		// a refresh token must not work as an access token, and an access token must not refresh
		mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + refresh))
				.andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + access + "\"}")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
				.content("{\"refreshToken\":\"" + refresh + "\"}")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.accessToken").isNotEmpty());
	}

	@Test
	void badCredentialsAndMissingTokenAreRejected() throws Exception {
		mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"identifier\":\"+919800000000\",\"password\":\"nope-nope-nope\"}"))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("BAD_CREDENTIALS"));
		mvc.perform(get("/api/v1/orgs/tree")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{not json"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("MALFORMED_REQUEST"));
		mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"phone\":\"12345\",\"password\":\"short\",\"fullName\":\"\"}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
	}
}
