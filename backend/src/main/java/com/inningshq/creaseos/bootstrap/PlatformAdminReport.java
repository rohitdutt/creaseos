package com.inningshq.creaseos.bootstrap;

import com.inningshq.creaseos.security.PlatformAdmins;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Logs who holds platform-wide powers on every start, so unexpected entries get noticed and removed. */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PlatformAdminReport implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(PlatformAdminReport.class);

	private final PlatformAdmins platformAdmins;

	public PlatformAdminReport(PlatformAdmins platformAdmins) {
		this.platformAdmins = platformAdmins;
	}

	@Override
	public void run(ApplicationArguments args) {
		List<PlatformAdmins.Admin> admins = platformAdmins.all();
		log.info("Platform administrators ({}): {}", admins.size(),
				admins.stream().map(a -> a.phone() + " (" + a.userId() + ")").collect(Collectors.joining(", ")));
	}
}
