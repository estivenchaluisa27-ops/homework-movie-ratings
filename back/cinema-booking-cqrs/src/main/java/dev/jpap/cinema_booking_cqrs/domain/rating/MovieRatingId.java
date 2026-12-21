package dev.jpap.cinema_booking_cqrs.domain.rating;

import java.util.UUID;

public record MovieRatingId(UUID value) {

	private static final int ABBREVIATED_LENGTH = 4;

	public static MovieRatingId generate() {
		return new MovieRatingId(UUID.randomUUID());
	}

	public String abbreviated() {
		return value.toString().substring(0, ABBREVIATED_LENGTH);
	}

}
