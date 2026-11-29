package com.inningshq.creaseos.notice;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.notice.NoticeDtos.NoticeRequest;
import com.inningshq.creaseos.notice.NoticeDtos.NoticeUpdate;
import com.inningshq.creaseos.notice.NoticeDtos.NoticeView;
import com.inningshq.creaseos.org.OrgRepository;
import com.inningshq.creaseos.outbox.OutboxService;
import com.inningshq.creaseos.player.AgeGroup;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeService {

	private final NoticeRepository notices;
	private final OrgRepository orgs;
	private final OrgScopeEvaluator scope;
	private final OutboxService outbox;

	public NoticeService(NoticeRepository notices, OrgRepository orgs, OrgScopeEvaluator scope, OutboxService outbox) {
		this.notices = notices;
		this.orgs = orgs;
		this.scope = scope;
		this.outbox = outbox;
	}

	@Transactional
	public NoticeView publish(NoticeRequest req, UUID callerId) {
		orgs.findById(req.orgId()).orElseThrow(() -> notFound("Organization"));
		scope.requireManageInstitution(callerId, req.orgId());
		checkWindow(req.eventStart(), req.eventEnd());
		Notice n = new Notice();
		n.setOrgId(req.orgId());
		n.setPublishedBy(callerId);
		apply(n, req.title(), req.body(), req.category(), req.targetAgeGroup(), req.eventStart(), req.eventEnd());
		n = notices.saveAndFlush(n);
		outbox.add("NOTICE", n.getId(), "NOTICE_PUBLISHED", "{\"noticeId\":\"" + n.getId() + "\",\"orgId\":\"" + n.getOrgId() + "\"}");
		return NoticeView.of(n);
	}

	@Transactional
	public NoticeView update(UUID id, NoticeUpdate req, UUID callerId) {
		Notice n = notices.findById(id).orElseThrow(() -> notFound("Notice"));
		scope.requireManageInstitution(callerId, n.getOrgId());
		if (n.getVersion() != req.version()) {
			throw new ApiException(HttpStatus.CONFLICT, "STALE_VERSION", "The notice changed since you opened it; reload and retry");
		}
		checkWindow(req.eventStart(), req.eventEnd());
		apply(n, req.title(), req.body(), req.category(), req.targetAgeGroup(), req.eventStart(), req.eventEnd());
		n = notices.saveAndFlush(n);
		outbox.add("NOTICE", n.getId(), "NOTICE_UPDATED", "{\"noticeId\":\"" + n.getId() + "\",\"orgId\":\"" + n.getOrgId() + "\"}");
		return NoticeView.of(n);
	}

	@Transactional(readOnly = true)
	public List<NoticeView> publicList(UUID orgId, NoticeCategory category, AgeGroup ageGroup, boolean eventsOnly,
			boolean includeDescendants, int limit) {
		return find(orgId, category, ageGroup, eventsOnly, includeDescendants, limit).stream().map(NoticeView::of).toList();
	}

	@Transactional(readOnly = true)
	public String calendar(UUID orgId, NoticeCategory category, AgeGroup ageGroup, boolean includeDescendants) {
		String name = orgs.findById(orgId).orElseThrow(() -> notFound("Organization")).getName();
		return IcsWriter.calendar(name + " notices", find(orgId, category, ageGroup, true, includeDescendants, 500));
	}

	private List<Notice> find(UUID orgId, NoticeCategory category, AgeGroup ageGroup, boolean eventsOnly,
			boolean includeDescendants, int limit) {
		orgs.findById(orgId).orElseThrow(() -> notFound("Organization"));
		int lim = Math.max(1, Math.min(limit, 500));
		String cat = category == null ? null : category.name();
		String age = ageGroup == null ? null : ageGroup.name();
		int ev = eventsOnly ? 1 : 0;
		return includeDescendants ? notices.forOrgAndDescendants(orgId, cat, age, ev, lim)
				: notices.forOrgAndAncestors(orgId, cat, age, ev, lim);
	}

	private static void apply(Notice n, String title, String body, NoticeCategory c, AgeGroup age, Instant start, Instant end) {
		n.setTitle(title.strip());
		n.setBody(body);
		n.setCategory(c);
		n.setTargetAgeGroup(age);
		n.setEventStart(start);
		n.setEventEnd(end);
	}

	private static void checkWindow(Instant start, Instant end) {
		if (end != null && start == null) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "EVENT_START_REQUIRED", "eventEnd needs eventStart");
		}
		if (start != null && end != null && end.isBefore(start)) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "EVENT_WINDOW", "eventEnd is before eventStart");
		}
	}

	private static ApiException notFound(String what) {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " not found");
	}
}
