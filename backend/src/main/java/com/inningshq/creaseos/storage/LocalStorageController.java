package com.inningshq.creaseos.storage;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Serves the signed upload/download URLs handed out by {@link LocalObjectStorage}. Unauthenticated by design (the
 * signature is the credential, like an S3 presigned URL); answers 404 when the app runs with S3 storage.
 */
@RestController
public class LocalStorageController {

	private final ObjectProvider<ObjectStorage> storage;

	public LocalStorageController(ObjectProvider<ObjectStorage> storage) {
		this.storage = storage;
	}

	@PutMapping("/api/v1/storage/local/**")
	public ResponseEntity<Void> upload(HttpServletRequest req, @RequestParam long exp, @RequestParam long len,
			@RequestParam("ct") String contentType, @RequestParam String sig) throws IOException {
		storage().put(key(req), exp, contentType, len, sig, req.getContentType(), req.getInputStream());
		return ResponseEntity.ok().build();
	}

	@GetMapping("/api/v1/storage/local/**")
	public ResponseEntity<Resource> download(HttpServletRequest req, @RequestParam long exp, @RequestParam String sig)
			throws IOException {
		Path file = storage().pathFor(key(req), exp, sig);
		return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).contentLength(Files.size(file))
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
				.header("X-Content-Type-Options", "nosniff")
				.cacheControl(CacheControl.noStore()).body(new FileSystemResource(file));
	}

	private LocalObjectStorage storage() {
		if (storage.getIfAvailable() instanceof LocalObjectStorage local) {
			return local;
		}
		throw new ResponseStatusException(HttpStatus.NOT_FOUND);
	}

	private static String key(HttpServletRequest req) {
		String path = (String) req.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE);
		return path.substring(LocalObjectStorage.URL_PREFIX.length());
	}
}
