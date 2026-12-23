package com.bultan.bultan.content;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.bultan.bultan.config.AppProperties;

/** Tells the public website to drop its cached pages after content changes. Off when no secret is set. */
@Component
public class SiteRefresher {
	private static final Logger log = LoggerFactory.getLogger(SiteRefresher.class);

	private final AppProperties props;
	private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(2)).build();

	public SiteRefresher(AppProperties props) {
		this.props = props;
	}

	public void refresh() {
		String secret = props.revalidateSecret();
		if (secret == null || secret.isBlank()) return;
		HttpRequest request = HttpRequest.newBuilder(URI.create(props.siteUrl().replaceAll("/$", "") + "/api/revalidate"))
				.timeout(Duration.ofSeconds(3)).header("x-revalidate-secret", secret)
				.POST(HttpRequest.BodyPublishers.noBody()).build();
		// Fire and forget: the save has already succeeded, and the site refreshes itself within a minute anyway.
		http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((r, e) -> {
			if (e != null) log.warn("Could not refresh the website cache: {}", e.toString());
			else if (r.statusCode() != 200) log.warn("Website cache refresh answered {}", r.statusCode());
		});
	}
}
