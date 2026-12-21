package dev.jpap.cinema_booking_cqrs.infrastructure.web.administration;

import dev.jpap.cinema_booking_cqrs.application.projection.SynchronizationMode;

record SynchronizationStatusResponse(
		SynchronizationMode mode,
		long artificialDelayMilliseconds,
		String boxOfficeReportCron,
		String movieRatingRankingCron) {
}
