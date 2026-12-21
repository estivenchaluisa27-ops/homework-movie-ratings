package dev.jpap.cinema_booking_cqrs.infrastructure.readmodel;

import java.time.LocalDate;

public final class ReadModelKeys {

	public static final String EVERY_KEY_PATTERN = "cinema:*";
	public static final String CINEMA_COMPLEXES = "cinema:cinema-complexes";
	public static final String TOP_RATED_MOVIES = "cinema:top-rated-movies";

	private ReadModelKeys() {
	}

	public static String showtimes(long cinemaComplexId, LocalDate date) {
		return "cinema:showtimes:%d:%s".formatted(cinemaComplexId, date);
	}

	public static String seatMapLayout(long screeningId) {
		return "cinema:seat-map:%d:layout".formatted(screeningId);
	}

	public static String takenSeats(long screeningId) {
		return "cinema:seat-map:%d:taken-seats".formatted(screeningId);
	}

	public static String customerTickets(long customerId) {
		return "cinema:customer-tickets:%d".formatted(customerId);
	}

	public static String boxOfficeReport(LocalDate date) {
		return "cinema:box-office-report:%s".formatted(date);
	}

	public static String movieRatings(long movieId) {
		return "cinema:movie-ratings:%d".formatted(movieId);
	}

	public static String movieRatingSummary(long movieId) {
		return "cinema:movie-rating-summary:%d".formatted(movieId);
	}

}
