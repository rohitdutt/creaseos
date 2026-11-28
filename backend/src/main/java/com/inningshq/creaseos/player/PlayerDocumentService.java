package com.inningshq.creaseos.player;

import com.inningshq.creaseos.common.ApiException;
import com.inningshq.creaseos.player.PlayerDtos.DocumentView;
import com.inningshq.creaseos.player.PlayerDtos.PresignUploadRequest;
import com.inningshq.creaseos.player.PlayerDtos.PresignUploadResponse;
import com.inningshq.creaseos.player.PlayerDtos.PresignViewResponse;
import com.inningshq.creaseos.security.OrgScopeEvaluator;
import com.inningshq.creaseos.storage.ObjectStorage;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** KYC documents live in a private bucket and are only reachable through 15 minute presigned URLs. */
@Service
public class PlayerDocumentService {

	static final Duration URL_TTL = Duration.ofMinutes(15);
	static final long MAX_BYTES = 5L * 1024 * 1024;
	static final Set<String> MIME_TYPES = Set.of("image/jpeg", "image/png", "application/pdf");

	private final PlayerDocumentRepository docs;
	private final PlayerAccess access;
	private final ObjectStorage storage;

	public PlayerDocumentService(PlayerDocumentRepository docs, PlayerAccess access, ObjectStorage storage) {
		this.docs = docs;
		this.access = access;
		this.storage = storage;
	}

	@Transactional
	public PresignUploadResponse presignUpload(UUID playerId, PresignUploadRequest req, UUID callerId) {
		Player p = access.load(playerId);
		access.requireManageOrSelf(callerId, p);
		if (!MIME_TYPES.contains(req.mimeType())) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "UNSUPPORTED_FILE_TYPE", "Only JPEG, PNG or PDF files are accepted");
		}
		if (req.fileSizeBytes() < 1 || req.fileSizeBytes() > MAX_BYTES) {
			throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "FILE_TOO_LARGE", "Files must be between 1 byte and 5 MB");
		}
		PlayerDocument d = new PlayerDocument();
		d.setPlayerId(playerId);
		d.setDocType(req.docType());
		d.setObjectKey("players/" + playerId + "/" + UUID.randomUUID());
		d.setMimeType(req.mimeType());
		d.setFileSizeBytes(req.fileSizeBytes());
		d.setSha256Checksum(req.sha256().toLowerCase());
		d = docs.saveAndFlush(d);
		var up = storage.presignPut(d.getObjectKey(), d.getMimeType(), d.getFileSizeBytes(), URL_TTL);
		return new PresignUploadResponse(d.getId(), up.url(), up.method(), up.headers(), URL_TTL.toSeconds());
	}

	/** Only administrators over the player's org, or that institution's own club manager / school coordinator. */
	@Transactional(readOnly = true)
	public PresignViewResponse presignView(UUID playerId, UUID documentId, UUID callerId) {
		Player p = access.load(playerId);
		if (!access.canManage(callerId, p)) {
			throw OrgScopeEvaluator.forbidden();
		}
		PlayerDocument d = docs.findByIdAndPlayerId(documentId, playerId)
				.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Document not found"));
		return new PresignViewResponse(storage.presignGet(d.getObjectKey(), URL_TTL), URL_TTL.toSeconds());
	}

	@Transactional(readOnly = true)
	public List<DocumentView> list(UUID playerId, UUID callerId) {
		Player p = access.load(playerId);
		access.requireManageOrSelf(callerId, p);
		return docs.findByPlayerId(playerId).stream().map(d -> new DocumentView(d.getId(), d.getDocType(),
				d.getMimeType(), d.getFileSizeBytes(), d.isVerified(), d.getUploadedAt())).toList();
	}
}
