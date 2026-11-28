package com.inningshq.creaseos.tournament;

import tools.jackson.databind.json.JsonMapper;

/** Shared mapper for the JSON rule columns. */
final class Json {

	static final JsonMapper MAPPER = JsonMapper.builder().build();

	private Json() {
	}

	static String write(Object o) {
		return MAPPER.writeValueAsString(o);
	}

	static <T> T read(String json, Class<T> type) {
		return MAPPER.readValue(json, type);
	}
}
