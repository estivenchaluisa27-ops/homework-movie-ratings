package dev.jpap.cinema_booking_cqrs.infrastructure.persistence;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.port.MovieRatingEligibility;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Repository
class MovieRatingEligibilityPersistenceAdapter implements MovieRatingEligibility {

	private static final String MOVIE_EXISTS = """
			select exists (
			       select 1
			       from movie
			       where movie.id = :movieId)""";

	private static final String CONFIRMED_PURCHASE = """
			select exists (
			       select 1
			       from ticket_purchase
			       join screening on screening.id = ticket_purchase.screening_id
			       where ticket_purchase.customer_id = :customerId
			         and screening.movie_id = :movieId
			         and ticket_purchase.status = 'CONFIRMED')""";

	private static final String STARTED_SCREENING = """
			select exists (
			       select 1
			       from ticket_purchase
			       join screening on screening.id = ticket_purchase.screening_id
			       where ticket_purchase.customer_id = :customerId
			         and screening.movie_id = :movieId
			         and ticket_purchase.status = 'CONFIRMED'
			         and screening.starts_at <= :currentTime)""";

	private final JdbcClient jdbcClient;

	MovieRatingEligibilityPersistenceAdapter(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	@Override
	public boolean movieExists(MovieId movieId) {
		return jdbcClient.sql(MOVIE_EXISTS)
				.param("movieId", movieId.value())
				.query(Boolean.class)
				.single();
	}

	@Override
	public boolean hasConfirmedPurchase(CustomerId customerId, MovieId movieId) {
		return jdbcClient.sql(CONFIRMED_PURCHASE)
				.param("customerId", customerId.value())
				.param("movieId", movieId.value())
				.query(Boolean.class)
				.single();
	}

	@Override
	public boolean hasStartedScreening(CustomerId customerId, MovieId movieId, Instant currentTime) {
		return jdbcClient.sql(STARTED_SCREENING)
				.param("customerId", customerId.value())
				.param("movieId", movieId.value())
				.param("currentTime", OffsetDateTime.ofInstant(currentTime, ZoneOffset.UTC))
				.query(Boolean.class)
				.single();
	}

}
