package dev.jpap.cinema_booking_cqrs.application.query;

import java.math.BigDecimal;
import java.util.List;

public record MovieShowtimesView(
		long movieId,
		String title,
		int durationInMinutes,
		String ageRating,
		BigDecimal averageRating,
		int ratingCount,
		List<ScreeningShowtimeView> screenings) {
}
