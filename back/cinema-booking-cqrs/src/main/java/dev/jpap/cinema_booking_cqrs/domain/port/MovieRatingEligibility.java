package dev.jpap.cinema_booking_cqrs.domain.port;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;

import java.time.Instant;

public interface MovieRatingEligibility {

	boolean movieExists(MovieId movieId);

	boolean hasConfirmedPurchase(CustomerId customerId, MovieId movieId);

	boolean hasStartedScreening(CustomerId customerId, MovieId movieId, Instant currentTime);

}
