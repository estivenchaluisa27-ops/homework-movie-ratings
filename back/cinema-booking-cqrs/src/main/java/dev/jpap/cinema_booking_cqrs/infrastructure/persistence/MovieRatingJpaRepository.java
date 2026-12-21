package dev.jpap.cinema_booking_cqrs.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface MovieRatingJpaRepository extends JpaRepository<MovieRatingJpaEntity, UUID> {

	Optional<MovieRatingJpaEntity> findByMovieIdAndCustomerId(Long movieId, Long customerId);

}
