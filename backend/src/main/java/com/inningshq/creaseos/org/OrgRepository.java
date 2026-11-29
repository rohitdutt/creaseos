package com.inningshq.creaseos.org;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OrgRepository extends JpaRepository<Organization, UUID> {

	boolean existsByCode(String code);

	java.util.Optional<Organization> findByCode(String code);

	@Query(value = "SELECT o.* FROM organizations o WHERE o.id IN "
			+ "(SELECT c.descendant_id FROM org_closure c WHERE c.ancestor_id IN (:roots))", nativeQuery = true)
	List<Organization> findSubtrees(Collection<UUID> roots);
}
