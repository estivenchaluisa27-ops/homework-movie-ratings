package dev.jpap.cinema_booking_cqrs.infrastructure.web.command;

import jakarta.validation.constraints.NotNull;

record RateMovieRequest(
		@NotNull Long movieId,
		@NotNull Long customerId,
		@NotNull Integer stars) {
}
