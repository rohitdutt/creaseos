package com.inningshq.creaseos.tournament;

import com.inningshq.creaseos.org.OrgType;
import java.util.EnumSet;
import java.util.Set;

/** Level-dependent rules kept in one place: who may field a team, and how strict KYC must be. */
public final class CompetitionRules {

	private static final Set<OrgType> SCHOOLS = EnumSet.of(OrgType.SCHOOL, OrgType.COLLEGE);
	private static final Set<OrgType> CLUBS = EnumSet.of(OrgType.CLUB, OrgType.ACADEMY, OrgType.CORPORATE);
	private static final Set<OrgType> LOCAL = EnumSet.of(OrgType.CLUB, OrgType.ACADEMY, OrgType.CORPORATE,
			OrgType.SCHOOL, OrgType.COLLEGE, OrgType.DISTRICT);

	private CompetitionRules() {
	}

	public static boolean teamAllowed(CompetitionLevel level, OrgType type) {
		return switch (level) {
			case SCHOOL, INTER_SCHOOL -> SCHOOLS.contains(type);
			case CLUB, INTER_CLUB -> CLUBS.contains(type);
			case DISTRICT, DIVISIONAL -> LOCAL.contains(type);
			case INTER_DIVISIONAL -> type == OrgType.DIVISION;
			case STATE -> type == OrgType.STATE || type == OrgType.DIVISION || type == OrgType.DISTRICT;
		};
	}

	/** School and casual club events may run light KYC; association competitions (inter-club and above) must be strict. */
	public static boolean strictKycRequired(CompetitionLevel level) {
		return switch (level) {
			case SCHOOL, INTER_SCHOOL, CLUB -> false;
			default -> true;
		};
	}
}
