package dev.jpap.cinema_booking_cqrs.infrastructure.persistence;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.port.MovieRatingRepository;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;
import dev.jpap.cinema_booking_cqrs.domain.rating.MovieRating;
import dev.jpap.cinema_booking_cqrs.domain.rating.MovieRatingId;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
class MovieRatingPersistenceAdapter implements MovieRatingRepository {

	private final MovieRatingJpaRepository movieRatingJpaRepository;

	MovieRatingPersistenceAdapter(MovieRatingJpaRepository movieRatingJpaRepository) {
		this.movieRatingJpaRepository = movieRatingJpaRepository;
	}

	@Override
	public Optional<MovieRating> findByMovieIdAndCustomerId(MovieId movieId, CustomerId customerId) {
		return movieRatingJpaRepository.findByMovieIdAndCustomerId(movieId.value(), customerId.value())
				.map(MovieRatingPersistenceAdapter::toDomain);
	}

	@Override
	public void save(MovieRating movieRating) {
		movieRatingJpaRepository.findById(movieRating.id().value()).ifPresentOrElse(
				storedMovieRating -> storedMovieRating.changeStars(movieRating.stars(), movieRating.ratedAt()),
				() -> movieRatingJpaRepository.save(toNewEntity(movieRating)));
	}

	private static MovieRating toDomain(MovieRatingJpaEntity movieRating) {
		return MovieRating.restore(
				new MovieRatingId(movieRating.id()),
				new MovieId(movieRating.movieId()),
				new CustomerId(movieRating.customerId()),
				movieRating.stars(),
				movieRating.ratedAt());
	}

	private static MovieRatingJpaEntity toNewEntity(MovieRating movieRating) {
		return new MovieRatingJpaEntity(
				movieRating.id().value(),
				movieRating.movieId().value(),
				movieRating.customerId().value(),
				movieRating.stars(),
				movieRating.ratedAt());
	}

}
