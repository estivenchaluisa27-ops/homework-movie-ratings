package dev.jpap.cinema_booking_cqrs.domain.exception;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;

public class MovieNotWatchedException extends BusinessRuleViolationException {

	public MovieNotWatchedException(CustomerId customerId, MovieId movieId) {
		super("Customer %d has no confirmed purchase for movie %d".formatted(customerId.value(), movieId.value()));
	}

}
