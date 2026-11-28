package com.inningshq.creaseos.player;

import java.time.LocalDate;
import java.time.Period;

public enum AgeGroup {
	U12(12, null), U14(14, null), U16(16, null), U19(19, null), U23(23, null), SENIOR(null, null), OPEN(null, null),
	WOMEN_U19(19, Gender.FEMALE), WOMEN_SENIOR(null, Gender.FEMALE);

	private final Integer under;
	private final Gender onlyGender;

	AgeGroup(Integer under, Gender onlyGender) {
		this.under = under;
		this.onlyGender = onlyGender;
	}

	/** Under-N groups: full years on the season's age cutoff date must be below N. Senior and open have no upper bound. */
	public boolean isEligible(LocalDate dateOfBirth, Gender gender, LocalDate ageCutoffDate) {
		if (onlyGender != null && gender != onlyGender) {
			return false;
		}
		if (under == null) {
			return true;
		}
		if (dateOfBirth.isAfter(ageCutoffDate)) {
			return true;
		}
		return Period.between(dateOfBirth, ageCutoffDate).getYears() < under;
	}
}
