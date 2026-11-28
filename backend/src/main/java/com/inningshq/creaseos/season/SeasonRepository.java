package com.inningshq.creaseos.season;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SeasonRepository extends JpaRepository<Season, UUID> {

	List<Season> findByOrgIdOrderByStartDateDesc(UUID orgId);

	boolean existsByOrgIdAndName(UUID orgId, String name);
}
