package com.bultan.bultan.audit;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.bultan.bultan.config.AppProperties;

@Configuration
public class AuditConfig {

	/** Background writer in production; runs inline when app.audit.async=false (tests). */
	@Bean(name = "auditExecutor", destroyMethod = "")
	Executor auditExecutor(AppProperties props) {
		if (!props.audit().async()) return Runnable::run;
		return Executors.newFixedThreadPool(2, r -> {
			Thread t = new Thread(r, "audit-writer");
			t.setDaemon(true);
			return t;
		});
	}
}
