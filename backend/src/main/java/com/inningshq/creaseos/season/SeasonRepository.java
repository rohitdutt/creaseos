package com.inningshq.creaseos.season;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SeasonRepository extends JpaRepository<Season, UUID> {

	List<Season> findByOrgIdOrderByStartDateDesc(UUID orgId);

	/** Seasons a competition at {@code orgId} may use: its own and those of every organization above it. */
	@Query(value = "SELECT s.* FROM seasons s JOIN org_closure c ON c.ancestor_id = s.org_id "
			+ "WHERE c.descendant_id = :orgId ORDER BY s.start_date DESC, c.depth", nativeQuery = true)
	List<Season> findUsableBy(UUID orgId);

	boolean existsByOrgIdAndName(UUID orgId, String name);
}
