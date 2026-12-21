package dev.jpap.cinema_booking_cqrs.domain.event;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;
import dev.jpap.cinema_booking_cqrs.domain.rating.MovieRatingId;
import dev.jpap.cinema_booking_cqrs.domain.shared.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record MovieRated(
		UUID eventId,
		Instant occurredAt,
		MovieRatingId movieRatingId,
		MovieId movieId,
		CustomerId customerId,
		int stars) implements DomainEvent {

	@Override
	public String aggregateId() {
		return movieRatingId.value().toString();
	}

}
