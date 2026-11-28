package com.inningshq.creaseos.roster;

import com.inningshq.creaseos.org.OrgType;
import java.util.Set;

public enum AffiliationTier {
	SCHOOL(Set.of(OrgType.SCHOOL, OrgType.COLLEGE)),
	CLUB(Set.of(OrgType.CLUB, OrgType.ACADEMY, OrgType.CORPORATE)),
	DIVISION_REP(Set.of(OrgType.DIVISION, OrgType.DISTRICT)),
	STATE_REP(Set.of(OrgType.STATE));

	private final Set<OrgType> orgTypes;

	AffiliationTier(Set<OrgType> orgTypes) {
		this.orgTypes = orgTypes;
	}

	public static AffiliationTier forOrgType(OrgType type) {
		for (AffiliationTier t : values()) {
			if (t.accepts(type)) {
				return t;
			}
		}
		throw new IllegalArgumentException("No affiliation tier for " + type);
	}

	public boolean accepts(OrgType type) {
		return orgTypes.contains(type);
	}

	/** School and club sides are put forward by the institution; division and state squads are selected. */
	public boolean isSelection() {
		return this == DIVISION_REP || this == STATE_REP;
	}
}
