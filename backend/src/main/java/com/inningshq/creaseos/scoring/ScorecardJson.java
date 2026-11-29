package com.inningshq.creaseos.scoring;

import tools.jackson.databind.json.JsonMapper;

public final class ScorecardJson {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private ScorecardJson() {
	}

	public static String write(Scorecard card) {
		return MAPPER.writeValueAsString(card);
	}

	public static Scorecard read(String json) {
		return MAPPER.readValue(json, Scorecard.class);
	}
}
