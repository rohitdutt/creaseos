package com.inningshq.creaseos.notice;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NoticeRepository extends JpaRepository<Notice, UUID> {

	/**
	 * Notices that apply to an organization: its own and those of every ancestor (an MPCA circular reaches IDCA clubs).
	 */
	@Query(value = "SELECT n.* FROM notices n WHERE (:category IS NULL OR n.category = :category) "
			+ "AND (:ageGroup IS NULL OR n.target_age_group IS NULL OR n.target_age_group = :ageGroup) "
			+ "AND (:eventsOnly = 0 OR n.event_start IS NOT NULL) "
			+ "AND n.org_id IN (SELECT c.ancestor_id FROM org_closure c WHERE c.descendant_id = :orgId) "
			+ "ORDER BY n.published_at DESC, n.id DESC LIMIT :limit", nativeQuery = true)
	List<Notice> forOrgAndAncestors(UUID orgId, String category, String ageGroup, int eventsOnly, int limit);

	/** Roll-up view for an association: everything published by it or anything below it. */
	@Query(value = "SELECT n.* FROM notices n WHERE (:category IS NULL OR n.category = :category) "
			+ "AND (:ageGroup IS NULL OR n.target_age_group IS NULL OR n.target_age_group = :ageGroup) "
			+ "AND (:eventsOnly = 0 OR n.event_start IS NOT NULL) "
			+ "AND n.org_id IN (SELECT c.descendant_id FROM org_closure c WHERE c.ancestor_id = :orgId) "
			+ "ORDER BY n.published_at DESC, n.id DESC LIMIT :limit", nativeQuery = true)
	List<Notice> forOrgAndDescendants(UUID orgId, String category, String ageGroup, int eventsOnly, int limit);
}
