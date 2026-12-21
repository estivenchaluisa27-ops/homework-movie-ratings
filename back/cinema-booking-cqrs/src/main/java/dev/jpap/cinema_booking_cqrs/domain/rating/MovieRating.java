package dev.jpap.cinema_booking_cqrs.domain.rating;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.event.MovieRated;
import dev.jpap.cinema_booking_cqrs.domain.exception.InvalidRatingStarsException;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;
import dev.jpap.cinema_booking_cqrs.domain.shared.AggregateRoot;

import java.time.Instant;
import java.util.UUID;

public class MovieRating extends AggregateRoot {

	private static final int MINIMUM_STARS = 1;
	private static final int MAXIMUM_STARS = 5;

	private final MovieRatingId id;
	private final MovieId movieId;
	private final CustomerId customerId;
	private int stars;
	private Instant ratedAt;

	private MovieRating(
			MovieRatingId id, MovieId movieId, CustomerId customerId, int stars, Instant ratedAt) {
		this.id = id;
		this.movieId = movieId;
		this.customerId = customerId;
		this.stars = stars;
		this.ratedAt = ratedAt;
	}

	public static MovieRating rate(
			MovieRatingId id, MovieId movieId, CustomerId customerId, int stars, Instant currentTime) {
		verifyStars(stars);
		MovieRating movieRating = new MovieRating(id, movieId, customerId, stars, currentTime);
		movieRating.registerRatedEvent(currentTime);
		return movieRating;
	}

	public static MovieRating restore(
			MovieRatingId id, MovieId movieId, CustomerId customerId, int stars, Instant ratedAt) {
		return new MovieRating(id, movieId, customerId, stars, ratedAt);
	}

	public void changeStars(int updatedStars, Instant currentTime) {
		verifyStars(updatedStars);
		stars = updatedStars;
		ratedAt = currentTime;
		registerRatedEvent(currentTime);
	}

	private static void verifyStars(int requestedStars) {
		if (requestedStars < MINIMUM_STARS || requestedStars > MAXIMUM_STARS) {
			throw new InvalidRatingStarsException(requestedStars);
		}
	}

	private void registerRatedEvent(Instant currentTime) {
		registerEvent(new MovieRated(
				UUID.randomUUID(),
				currentTime,
				id,
				movieId,
				customerId,
				stars));
	}

	public MovieRatingId id() {
		return id;
	}

	public MovieId movieId() {
		return movieId;
	}

	public CustomerId customerId() {
		return customerId;
	}

	public int stars() {
		return stars;
	}

	public Instant ratedAt() {
		return ratedAt;
	}

}
