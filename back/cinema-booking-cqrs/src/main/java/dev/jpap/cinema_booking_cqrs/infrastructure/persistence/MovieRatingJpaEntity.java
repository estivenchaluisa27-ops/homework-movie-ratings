package dev.jpap.cinema_booking_cqrs.infrastructure.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "movie_rating")
class MovieRatingJpaEntity {

	@Id
	private UUID id;
	private Long movieId;
	private Long customerId;
	private int stars;
	private Instant ratedAt;

	protected MovieRatingJpaEntity() {
	}

	MovieRatingJpaEntity(UUID id, Long movieId, Long customerId, int stars, Instant ratedAt) {
		this.id = id;
		this.movieId = movieId;
		this.customerId = customerId;
		this.stars = stars;
		this.ratedAt = ratedAt;
	}

	void changeStars(int updatedStars, Instant updatedRatedAt) {
		this.stars = updatedStars;
		this.ratedAt = updatedRatedAt;
	}

	UUID id() {
		return id;
	}

	Long movieId() {
		return movieId;
	}

	Long customerId() {
		return customerId;
	}

	int stars() {
		return stars;
	}

	Instant ratedAt() {
		return ratedAt;
	}

}
