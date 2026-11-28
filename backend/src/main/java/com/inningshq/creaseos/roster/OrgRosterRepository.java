package com.inningshq.creaseos.roster;

import com.inningshq.creaseos.player.AgeGroup;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrgRosterRepository extends JpaRepository<OrgRoster, UUID> {

	List<OrgRoster> findByMemberOrgIdOrderByCreatedAtAsc(UUID memberOrgId);

	boolean existsByPlayerIdAndSeasonLabelAndAffiliationTierAndAgeGroupAndStatusIn(UUID playerId, String seasonLabel,
			AffiliationTier tier, AgeGroup ageGroup, Collection<RosterStatus> statuses);
}
