package com.inningshq.creaseos.player;

import jakarta.persistence.EntityManager;
import java.time.Year;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Human-readable ids such as MP-2026-000142, from a per-year counter row (atomic under concurrency). */
@Component
public class PlayerCodeGenerator {

	private final EntityManager em;
	private final String prefix;

	public PlayerCodeGenerator(EntityManager em, @Value("${app.player-code-prefix:MP}") String prefix) {
		this.em = em;
		this.prefix = prefix;
	}

	/** Must run inside the caller's transaction. */
	public String next() {
		int year = Year.now().getValue();
		em.createNativeQuery("INSERT INTO player_code_seq (year_no, last_val) VALUES (:y, LAST_INSERT_ID(1)) "
				+ "ON DUPLICATE KEY UPDATE last_val = LAST_INSERT_ID(last_val + 1)").setParameter("y", year)
				.executeUpdate();
		long n = ((Number) em.createNativeQuery("SELECT LAST_INSERT_ID()").getSingleResult()).longValue();
		return String.format("%s-%d-%06d", prefix, year, n);
	}
}
