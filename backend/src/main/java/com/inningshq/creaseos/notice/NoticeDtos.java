package com.inningshq.creaseos.notice;

import com.inningshq.creaseos.player.AgeGroup;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class NoticeDtos {

	private NoticeDtos() {
	}

	public record NoticeRequest(@NotNull UUID orgId, @NotBlank @Size(max = 250) String title,
			@NotBlank @Size(max = 20000) String body, @NotNull NoticeCategory category, AgeGroup targetAgeGroup,
			Instant eventStart, Instant eventEnd) {
	}

	/** Edit; `version` is the value the editor last saw, so two admins cannot silently overwrite each other. */
	public record NoticeUpdate(@NotBlank @Size(max = 250) String title, @NotBlank @Size(max = 20000) String body,
			@NotNull NoticeCategory category, AgeGroup targetAgeGroup, Instant eventStart, Instant eventEnd,
			@NotNull Long version) {
	}

	public record NoticeView(UUID id, UUID orgId, String title, String body, NoticeCategory category,
			AgeGroup targetAgeGroup, Instant eventStart, Instant eventEnd, Instant publishedAt, long version) {

		static NoticeView of(Notice n) {
			return new NoticeView(n.getId(), n.getOrgId(), n.getTitle(), n.getBody(), n.getCategory(), n.getTargetAgeGroup(),
					n.getEventStart(), n.getEventEnd(), n.getPublishedAt(), n.getVersion());
		}
	}
}
