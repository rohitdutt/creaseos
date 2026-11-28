package com.inningshq.creaseos.scoring;

import tools.jackson.databind.json.JsonMapper;

final class ScorecardJson {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private ScorecardJson() {
	}

	static String write(Scorecard card) {
		return MAPPER.writeValueAsString(card);
	}
}
