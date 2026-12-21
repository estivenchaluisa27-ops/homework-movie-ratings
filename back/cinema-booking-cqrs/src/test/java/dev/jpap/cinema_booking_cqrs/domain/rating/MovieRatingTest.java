package dev.jpap.cinema_booking_cqrs.domain.rating;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.event.MovieRated;
import dev.jpap.cinema_booking_cqrs.domain.exception.InvalidRatingStarsException;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class MovieRatingTest {

	private static final Instant CURRENT_TIME = Instant.parse("2030-05-10T15:00:00Z");
	private static final MovieId MOVIE_ID = new MovieId(1);
	private static final CustomerId CUSTOMER_ID = new CustomerId(1);

	@Test
	void shouldRegisterMovieRatedEventWhenRating() {
		MovieRating movieRating = MovieRating.rate(MovieRatingId.generate(), MOVIE_ID, CUSTOMER_ID, 4, CURRENT_TIME);

		assertThat(movieRating.stars()).isEqualTo(4);
		assertThat(movieRating.ratedAt()).isEqualTo(CURRENT_TIME);
		assertThat(movieRating.releaseRegisteredEvents()).singleElement()
				.isInstanceOfSatisfying(MovieRated.class, event -> {
					assertThat(event.movieRatingId()).isEqualTo(movieRating.id());
					assertThat(event.movieId()).isEqualTo(MOVIE_ID);
					assertThat(event.customerId()).isEqualTo(CUSTOMER_ID);
					assertThat(event.stars()).isEqualTo(4);
					assertThat(event.occurredAt()).isEqualTo(CURRENT_TIME);
					assertThat(event.aggregateId()).isEqualTo(movieRating.id().value().toString());
				});
	}

	@Test
	void shouldRegisterMovieRatedEventWhenRatingIsReplaced() {
		MovieRating movieRating = MovieRating.restore(
				MovieRatingId.generate(), MOVIE_ID, CUSTOMER_ID, 2, CURRENT_TIME.minus(Duration.ofMinutes(5)));

		movieRating.changeStars(5, CURRENT_TIME);

		assertThat(movieRating.stars()).isEqualTo(5);
		assertThat(movieRating.ratedAt()).isEqualTo(CURRENT_TIME);
		assertThat(movieRating.releaseRegisteredEvents()).singleElement()
				.isInstanceOfSatisfying(MovieRated.class, event -> {
					assertThat(event.movieRatingId()).isEqualTo(movieRating.id());
					assertThat(event.stars()).isEqualTo(5);
					assertThat(event.occurredAt()).isEqualTo(CURRENT_TIME);
				});
	}

	@Test
	void shouldRejectStarsBelowTheMinimum() {
		assertThatExceptionOfType(InvalidRatingStarsException.class)
				.isThrownBy(() -> MovieRating.rate(MovieRatingId.generate(), MOVIE_ID, CUSTOMER_ID, 0, CURRENT_TIME))
				.withMessageContaining("0");
		assertThatExceptionOfType(InvalidRatingStarsException.class)
				.isThrownBy(() -> MovieRating.rate(MovieRatingId.generate(), MOVIE_ID, CUSTOMER_ID, -1, CURRENT_TIME));
	}

	@Test
	void shouldRejectStarsAboveTheMaximum() {
		assertThatExceptionOfType(InvalidRatingStarsException.class)
				.isThrownBy(() -> MovieRating.rate(MovieRatingId.generate(), MOVIE_ID, CUSTOMER_ID, 6, CURRENT_TIME))
				.withMessageContaining("6");
	}

	@Test
	void shouldRejectInvalidStarsWhenRatingIsReplaced() {
		MovieRating movieRating = MovieRating.restore(
				MovieRatingId.generate(), MOVIE_ID, CUSTOMER_ID, 2, CURRENT_TIME.minus(Duration.ofMinutes(5)));

		assertThatExceptionOfType(InvalidRatingStarsException.class)
				.isThrownBy(() -> movieRating.changeStars(6, CURRENT_TIME));

		assertThat(movieRating.stars()).isEqualTo(2);
		assertThat(movieRating.ratedAt()).isEqualTo(CURRENT_TIME.minus(Duration.ofMinutes(5)));
		assertThat(movieRating.releaseRegisteredEvents()).isEmpty();
	}

	@Test
	void shouldRestoreWithoutRegisteringEvents() {
		MovieRating movieRating = MovieRating.restore(
				MovieRatingId.generate(), MOVIE_ID, CUSTOMER_ID, 3, CURRENT_TIME);

		assertThat(movieRating.movieId()).isEqualTo(MOVIE_ID);
		assertThat(movieRating.customerId()).isEqualTo(CUSTOMER_ID);
		assertThat(movieRating.stars()).isEqualTo(3);
		assertThat(movieRating.ratedAt()).isEqualTo(CURRENT_TIME);
		assertThat(movieRating.releaseRegisteredEvents()).isEmpty();
	}

}
