package com.bultan.bultan.audit;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import com.bultan.bultan.config.AppProperties;

/**
 * Turns an IP address into "City, Region, Country".
 * Public IPs are looked up on ip-api.com (the IP is sent to that service) and cached; switch it off with
 * app.audit.geo-enabled=false. Private and loopback addresses are labelled locally without any lookup.
 */
@Service
public class GeoLocationService {
	private static final Logger log = LoggerFactory.getLogger(GeoLocationService.class);

	private final boolean enabled;
	private final ObjectMapper mapper;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
	private final Map<String, String> cache = new ConcurrentHashMap<>();

	public GeoLocationService(AppProperties props, ObjectMapper mapper) {
		this.enabled = props.audit().geoEnabled();
		this.mapper = mapper;
	}

	public String lookup(String ip) {
		if (ip == null || ip.isBlank()) return "Unknown";
		if (isLocal(ip)) return "Local network";
		if (!enabled) return "Unknown";
		return cache.computeIfAbsent(ip, this::fetch);
	}

	@SuppressWarnings("unchecked")
	private String fetch(String ip) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create("http://ip-api.com/json/" + ip + "?fields=status,country,regionName,city"))
					.timeout(Duration.ofSeconds(2)).GET().build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			Map<String, Object> body = mapper.readValue(response.body(), Map.class);
			if (!"success".equals(body.get("status"))) return "Unknown";
			StringBuilder out = new StringBuilder();
			for (String key : new String[] { "city", "regionName", "country" }) {
				Object value = body.get(key);
				if (value instanceof String s && !s.isBlank()) {
					if (!out.isEmpty()) out.append(", ");
					out.append(s);
				}
			}
			return out.isEmpty() ? "Unknown" : out.toString();
		} catch (Exception e) {
			log.debug("Geo lookup failed for {}: {}", ip, e.toString());
			return "Unknown";
		}
	}

	static boolean isLocal(String ip) {
		try {
			InetAddress a = InetAddress.getByName(ip);
			return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress();
		} catch (Exception e) {
			return false;
		}
	}
}
