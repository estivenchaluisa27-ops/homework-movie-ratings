package dev.jpap.cinema_booking_cqrs.infrastructure.readmodel;

import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingSummaryView;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;

public final class MovieRatingSummaries {

	private static final int AVERAGE_SCALE = 2;
	private static final BigDecimal NO_AVERAGE = BigDecimal.ZERO.setScale(AVERAGE_SCALE);

	private MovieRatingSummaries() {
	}

	public static MovieRatingSummaryView summarize(long movieId, Collection<MovieRatingEntry> entries) {
		if (entries.isEmpty()) {
			return new MovieRatingSummaryView(movieId, NO_AVERAGE, 0);
		}
		long starsTotal = entries.stream().mapToLong(MovieRatingEntry::stars).sum();
		BigDecimal average = BigDecimal.valueOf(starsTotal)
				.divide(BigDecimal.valueOf(entries.size()), AVERAGE_SCALE, RoundingMode.HALF_UP);
		return new MovieRatingSummaryView(movieId, average, entries.size());
	}

}
