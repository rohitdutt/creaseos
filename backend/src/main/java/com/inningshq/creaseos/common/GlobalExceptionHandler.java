package com.inningshq.creaseos.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import tools.jackson.databind.exc.InvalidFormatException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<ApiResponse<Void>> handleApi(ApiException ex) {
		return ResponseEntity.status(ex.getStatus()).body(ApiResponse.failure(ex.getCode(), ex.getMessage()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
		String message = ex.getBindingResult().getFieldErrors().stream()
				.map(e -> e.getField() + ": " + e.getDefaultMessage())
				.reduce((a, b) -> a + "; " + b).orElse("Validation failed");
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.failure("VALIDATION_FAILED", message));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ApiResponse<Void>> handleUnreadable(HttpMessageNotReadableException ex) {
		log.debug("Unreadable request body: {}", ex.getMostSpecificCause().getMessage());
		if (ex.getCause() instanceof InvalidFormatException ife && !ife.getPath().isEmpty()) {
			// A wrongly typed field (e.g. a non-UUID id): name the field so the caller can fix it.
			String field = ife.getPath().stream().map(r -> r.getPropertyName() != null ? r.getPropertyName() : "[" + r.getIndex() + "]")
					.reduce((a, b) -> a + "." + b).orElse("body");
			String type = ife.getTargetType() == null ? "the expected type" : ife.getTargetType().getSimpleName();
			String value = String.valueOf(ife.getValue());
			if (value.length() > 40) {
				value = value.substring(0, 40) + "...";
			}
			return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.failure("VALIDATION_FAILED",
					field + ": '" + value + "' is not a valid " + type));
		}
		return ResponseEntity.status(HttpStatus.BAD_REQUEST)
				.body(ApiResponse.failure("MALFORMED_REQUEST", "Request body is missing or malformed"));
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ApiResponse<Void>> handleIntegrity(DataIntegrityViolationException ex) {
		log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(ApiResponse.failure("CONFLICT", "The request conflicts with existing data"));
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) throws Exception {
		if (ex instanceof ErrorResponse er) {
			// Framework exceptions (bad JSON, wrong method, missing parameter...) keep their own status.
			HttpStatus status = HttpStatus.resolve(er.getStatusCode().value());
			return ResponseEntity.status(er.getStatusCode()).body(ApiResponse.failure(
					status == null ? "ERROR" : status.name(), status == null ? "Request failed" : status.getReasonPhrase()));
		}
		log.error("Unhandled exception", ex);
		return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
				.body(ApiResponse.failure("INTERNAL_ERROR", "Unexpected error"));
	}
}
