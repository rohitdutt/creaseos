package com.inningshq.creaseos;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** Boots the full context against a real MySQL (see README for the DB_URL used in tests). */
@SpringBootTest
@org.springframework.test.context.ActiveProfiles("test")
class CreaseosApplicationTests {

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void contextLoadsAndDatabaseIsMySql() {
		String version = jdbc.queryForObject("select version()", String.class);
		assertThat(version).isNotBlank();
		assertThat(jdbc.queryForObject("select @@session.time_zone", String.class)).isNotBlank();
	}
}
