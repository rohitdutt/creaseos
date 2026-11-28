package com.inningshq.creaseos.scoring;

import com.inningshq.creaseos.tournament.TossDecision;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ScoringDtos {

	private ScoringDtos() {
	}

	public record TossRequest(@NotNull UUID winnerTeamId, @NotNull TossDecision decision) {
	}

	/** One scorer action. The client picks clientEventUuid, so a retried upload is recognised. */
	public record EventInput(@NotNull UUID clientEventUuid, BallEventType eventType, UUID targetEventUuid,
			@NotNull @Min(1) @Max(4) Integer inningsNo, @NotNull @Min(0) @Max(200) Integer overNo,
			@NotNull @Min(0) @Max(30) Integer ballNo,
			UUID battingTeamId, UUID strikerId, UUID nonStrikerId, UUID bowlerId, @Min(0) @Max(7) Integer runsOffBat,
			ExtraType extraType, @Min(0) @Max(20) Integer extraRuns, Boolean wicket, WicketType wicketType,
			UUID dismissedPlayerId, UUID fielderId, @Min(0) @Max(1000) Integer wagonX,
			@Min(0) @Max(1000) Integer wagonY, @NotNull Instant recordedAtClient) {

		/** Absent runs mean zero, which keeps the offline payload small. */
		public EventInput {
			runsOffBat = runsOffBat == null ? 0 : runsOffBat;
			extraRuns = extraRuns == null ? 0 : extraRuns;
		}

		public BallEventType type() {
			return eventType == null ? BallEventType.DELIVERY : eventType;
		}
	}

	public record BatchRequest(@NotEmpty @Size(max = 500) List<@Valid @NotNull EventInput> events) {
	}

	public record BatchResult(int accepted, int duplicates, int lastSeqNo, Scorecard.Live live, List<String> warnings) {
	}
}
