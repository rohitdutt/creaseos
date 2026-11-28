package com.inningshq.creaseos.common;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Uniform success/error envelope for REST responses. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, T data, ApiError error) {

	public static <T> ApiResponse<T> ok(T data) {
		return new ApiResponse<>(true, data, null);
	}

	public static <T> ApiResponse<T> failure(String code, String message) {
		return new ApiResponse<>(false, null, new ApiError(code, message));
	}

	public record ApiError(String code, String message) {
	}
}
