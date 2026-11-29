package com.inningshq.creaseos.finance;

public enum TxnType {
	CLUB_AFFILIATION, SCHOOL_ENTRY, PLAYER_REG, TOURNAMENT_ENTRY, DONATION, SPONSORSHIP, OFFICIAL_HONORARIUM;

	/** Fee types that carry GST; donations are outside GST. */
	public boolean gstApplies() {
		return this != DONATION && this != OFFICIAL_HONORARIUM;
	}

	public boolean scheduled() {
		return this == CLUB_AFFILIATION || this == SCHOOL_ENTRY || this == PLAYER_REG || this == TOURNAMENT_ENTRY;
	}
}
