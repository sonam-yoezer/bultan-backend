package com.bultan.bultan.common;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {
	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<Map<String, Object>> api(ApiException e) {
		return body(e.status(), e.getMessage(), e.code());
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<Map<String, Object>> invalid(MethodArgumentNotValidException e) {
		String message = e.getBindingResult().getFieldErrors().stream()
				.map(f -> f.getDefaultMessage()).findFirst().orElse("Please check the details and try again.");
		return body(HttpStatus.BAD_REQUEST, message, null);
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MissingServletRequestPartException.class })
	ResponseEntity<Map<String, Object>> unreadable(Exception e) {
		return body(HttpStatus.BAD_REQUEST, "That request couldn’t be read. Please check it and try again.", null);
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ResponseEntity<Map<String, Object>> tooLarge(Exception e) {
		return body(HttpStatus.CONTENT_TOO_LARGE, "That photo is over 8 MB. Choose a smaller one.", null);
	}

	@ExceptionHandler(NoResourceFoundException.class)
	ResponseEntity<Map<String, Object>> noResource(Exception e) {
		return body(HttpStatus.NOT_FOUND, "Not found.", null);
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<Map<String, Object>> other(Exception e) {
		log.error("Unhandled error", e);
		return body(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.", null);
	}

	private static ResponseEntity<Map<String, Object>> body(HttpStatus status, String message, String code) {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("message", message);
		if (code != null) map.put("code", code);
		return ResponseEntity.status(status).body(map);
	}
}
