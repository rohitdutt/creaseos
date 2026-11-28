package com.inningshq.creaseos.org;

import java.util.Set;

public enum OrgType {
	STATE, DIVISION, DISTRICT, CLUB, ACADEMY, SCHOOL, COLLEGE, CORPORATE;

	private static final Set<OrgType> INSTITUTIONS = Set.of(CLUB, ACADEMY, SCHOOL, COLLEGE, CORPORATE);

	/** Institutions are leaves of the tree: they take part in competitions but never govern other orgs. */
	public boolean isInstitution() {
		return INSTITUTIONS.contains(this);
	}
}
