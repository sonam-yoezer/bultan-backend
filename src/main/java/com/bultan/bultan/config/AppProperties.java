package com.bultan.bultan.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("app")
public record AppProperties(
		Mail mail,
		String siteUrl,
		String publicBaseUrl,
		@DefaultValue("") String revalidateSecret,
		Cors cors,
		Upload upload,
		Audit audit,
		Auth auth) {

	public record Mail(@DefaultValue("no-reply@builtan.com.au") String from) {}

	public record Cors(@DefaultValue("http://localhost:3000") List<String> allowedOrigins) {}

	public record Upload(@DefaultValue("uploads") String dir, @DefaultValue("") String tokenSecret) {}

	public record Audit(@DefaultValue("true") boolean async, @DefaultValue("true") boolean geoEnabled) {}

	public record Auth(
			@DefaultValue("5") int maxFailedAttempts,
			@DefaultValue("15") int lockMinutes,
			@DefaultValue("30") int rememberDays) {}
}
