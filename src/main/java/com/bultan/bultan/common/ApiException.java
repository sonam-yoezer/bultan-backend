package com.bultan.bultan.common;

import org.springframework.http.HttpStatus;

/** An error the client should see. The message is shown to the user as written, so keep it plain. */
public class ApiException extends RuntimeException {
	private final HttpStatus status;
	private final String code;

	public ApiException(HttpStatus status, String message) {
		this(status, message, null);
	}

	public ApiException(HttpStatus status, String message, String code) {
		super(message);
		this.status = status;
		this.code = code;
	}

	public HttpStatus status() { return status; }
	public String code() { return code; }

	public static ApiException badRequest(String message) { return new ApiException(HttpStatus.BAD_REQUEST, message); }
	public static ApiException notFound(String message) { return new ApiException(HttpStatus.NOT_FOUND, message); }
	public static ApiException forbidden(String message) { return new ApiException(HttpStatus.FORBIDDEN, message); }
	public static ApiException conflict(String message) { return new ApiException(HttpStatus.CONFLICT, message); }
}
