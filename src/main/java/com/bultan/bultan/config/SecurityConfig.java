package com.bultan.bultan.config;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.ObjectMapper;

import com.bultan.bultan.audit.AuditFilter;
import com.bultan.bultan.audit.AuditService;
import com.bultan.bultan.auth.SessionUserFilter;
import com.bultan.bultan.user.UserRepository;

@Configuration
public class SecurityConfig {

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder(10);
	}

	/** Sign-in is handled by AuthService; this only stops Boot from inventing a default user. */
	@Bean
	UserDetailsService userDetailsService() {
		return username -> { throw new UsernameNotFoundException("Not used"); };
	}

	@Bean
	SecurityFilterChain chain(HttpSecurity http, AuditService audit, UserRepository users, ObjectMapper mapper,
			@Value("${springdoc.api-docs.enabled:false}") boolean swagger) throws Exception {
		http
				.csrf(AbstractHttpConfigurer::disable) // JSON-only API + SameSite session cookie + CORS allow-list (see README)
				.cors(Customizer.withDefaults())
				.formLogin(AbstractHttpConfigurer::disable)
				.httpBasic(AbstractHttpConfigurer::disable)
				.logout(AbstractHttpConfigurer::disable)
				.authorizeHttpRequests(a -> {
					if (swagger) {
						a.requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml").permitAll();
					}
					a
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						.requestMatchers(HttpMethod.POST, "/auth/sign-in", "/auth/register", "/auth/sign-out").permitAll()
						.requestMatchers(HttpMethod.GET, "/auth/session").permitAll()
						.requestMatchers(HttpMethod.GET, "/content/**", "/files/*").permitAll()
						// Presigned-style upload: the signed token in the URL is the authorisation.
						.requestMatchers(HttpMethod.POST, "/uploads/*").permitAll()
						.requestMatchers("/content/**", "/admin/**").hasRole("ADMIN")
						.requestMatchers("/staff/**").hasAnyRole("STAFF", "ADMIN")
						.anyRequest().authenticated();
				})
				.exceptionHandling(e -> e
						.authenticationEntryPoint((req, res, ex) -> json(mapper, res, 401, "Please sign in to continue."))
						.accessDeniedHandler((req, res, ex) -> json(mapper, res, 403, "You don’t have access to that.")))
				.addFilterBefore(new AuditFilter(audit), SecurityContextHolderFilter.class)
				.addFilterBefore(new SessionUserFilter(users, mapper), AnonymousAuthenticationFilter.class);
		return http.build();
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(AppProperties props) {
		CorsConfiguration cors = new CorsConfiguration();
		cors.setAllowedOrigins(props.cors().allowedOrigins());
		cors.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
		cors.setAllowedHeaders(List.of("Content-Type", "Accept"));
		cors.setAllowCredentials(true);
		cors.setMaxAge(3600L);
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", cors);
		return source;
	}

	private static void json(ObjectMapper mapper, jakarta.servlet.http.HttpServletResponse res, int status, String message) throws java.io.IOException {
		res.setStatus(status);
		res.setContentType("application/json;charset=UTF-8");
		mapper.writeValue(res.getOutputStream(), Map.of("message", message));
	}
}
