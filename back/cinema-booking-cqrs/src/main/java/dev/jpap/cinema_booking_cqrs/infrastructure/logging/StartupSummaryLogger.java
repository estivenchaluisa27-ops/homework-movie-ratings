package dev.jpap.cinema_booking_cqrs.infrastructure.logging;

import dev.jpap.cinema_booking_cqrs.infrastructure.configuration.SynchronizationProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class StartupSummaryLogger {

	private static final Logger LOGGER = LoggerFactory.getLogger(StartupSummaryLogger.class);

	private final SynchronizationProperties synchronizationProperties;

	StartupSummaryLogger(SynchronizationProperties synchronizationProperties) {
		this.synchronizationProperties = synchronizationProperties;
	}

	@EventListener(ApplicationReadyEvent.class)
	void logStartupSummary() {
		LOGGER.info("CineCentral ready synchronization={} artificialDelay={}ms boxOfficeReportCron=\"{}\" movieRatingRankingCron=\"{}\"",
				synchronizationProperties.mode(),
				synchronizationProperties.eventual().artificialDelay().toMillis(),
				synchronizationProperties.boxOfficeReport().cron(),
				synchronizationProperties.movieRatingRanking().cron());
	}

}
