package com.inningshq.creaseos.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Small helpers shared by the HTTP-level integration tests. */
public class ApiTestSupport {

	/** Generated per test run so no password literal lives in the repository. */
	public static final String PASSWORD = "pw-" + UUID.randomUUID();

	private final MockMvc mvc;

	public ApiTestSupport(MockMvc mvc) {
		this.mvc = mvc;
	}

	public static String unique(String prefix) {
		return prefix + "_" + Long.toString(ThreadLocalRandom.current().nextLong(1_000_000L, 9_999_999L), 36);
	}

	public static String randomPhone() {
		return "+9198" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
	}

	/** Registers a user and returns {id, phone, accessToken}. */
	public TestUser registerAndLogin(String name) throws Exception {
		String phone = randomPhone();
		String reg = "{\"phone\":\"" + phone + "\",\"password\":\"" + PASSWORD + "\",\"fullName\":\"" + name + "\"}";
		String body = mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(reg))
				.andReturn().getResponse().getContentAsString();
		UUID id = UUID.fromString(JsonPath.read(body, "$.data.id"));
		String login = "{\"identifier\":\"" + phone + "\",\"password\":\"" + PASSWORD + "\"}";
		String lb = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(login))
				.andReturn().getResponse().getContentAsString();
		return new TestUser(id, phone, JsonPath.read(lb, "$.data.accessToken"));
	}

	public ResultActions get(String url, TestUser as) throws Exception {
		return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).header("Authorization", "Bearer " + as.token()));
	}

	public ResultActions postJson(String url, String body, TestUser as) throws Exception {
		var req = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
		if (as != null) {
			req = req.header("Authorization", "Bearer " + as.token());
		}
		return mvc.perform(req);
	}

	public ResultActions patchJson(String url, String body, TestUser as) throws Exception {
		return mvc.perform(patch(url).contentType(MediaType.APPLICATION_JSON).content(body)
				.header("Authorization", "Bearer " + as.token()));
	}

	/** Reads a JsonPath value out of a finished request. */
	public static <T> T read(ResultActions r, String path) throws Exception {
		return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
	}

	public static String randomAadhaar() {
		return String.valueOf(2 + ThreadLocalRandom.current().nextInt(8))
				+ String.format("%011d", ThreadLocalRandom.current().nextLong(100_000_000_000L));
	}

	public record TestUser(UUID id, String phone, String token) {
	}
}
