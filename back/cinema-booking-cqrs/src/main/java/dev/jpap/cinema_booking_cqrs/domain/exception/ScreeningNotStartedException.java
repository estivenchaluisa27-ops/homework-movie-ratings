package dev.jpap.cinema_booking_cqrs.domain.exception;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;

public class ScreeningNotStartedException extends BusinessRuleViolationException {

	public ScreeningNotStartedException(CustomerId customerId, MovieId movieId) {
		super("Customer %d cannot rate movie %d before a screening starts".formatted(customerId.value(), movieId.value()));
	}

}
