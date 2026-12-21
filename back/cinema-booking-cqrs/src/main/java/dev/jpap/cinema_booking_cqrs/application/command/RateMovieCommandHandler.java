package dev.jpap.cinema_booking_cqrs.application.command;

import dev.jpap.cinema_booking_cqrs.application.correlation.CorrelationContext;
import dev.jpap.cinema_booking_cqrs.domain.exception.MovieNotWatchedException;
import dev.jpap.cinema_booking_cqrs.domain.exception.NotFoundException;
import dev.jpap.cinema_booking_cqrs.domain.exception.ScreeningNotStartedException;
import dev.jpap.cinema_booking_cqrs.domain.port.CustomerRepository;
import dev.jpap.cinema_booking_cqrs.domain.port.DomainEventPublisher;
import dev.jpap.cinema_booking_cqrs.domain.port.MovieRatingEligibility;
import dev.jpap.cinema_booking_cqrs.domain.port.MovieRatingRepository;
import dev.jpap.cinema_booking_cqrs.domain.rating.MovieRating;
import dev.jpap.cinema_booking_cqrs.domain.rating.MovieRatingId;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class RateMovieCommandHandler {

	private final TransactionalCommandExecution commandExecution;
	private final CustomerRepository customerRepository;
	private final MovieRatingRepository movieRatingRepository;
	private final MovieRatingEligibility movieRatingEligibility;
	private final DomainEventPublisher domainEventPublisher;
	private final Clock clock;

	public RateMovieCommandHandler(
			TransactionalCommandExecution commandExecution,
			CustomerRepository customerRepository,
			MovieRatingRepository movieRatingRepository,
			MovieRatingEligibility movieRatingEligibility,
			DomainEventPublisher domainEventPublisher,
			Clock clock) {
		this.commandExecution = commandExecution;
		this.customerRepository = customerRepository;
		this.movieRatingRepository = movieRatingRepository;
		this.movieRatingEligibility = movieRatingEligibility;
		this.domainEventPublisher = domainEventPublisher;
		this.clock = clock;
	}

	public MovieRatingId rateMovie(RateMovieCommand command) {
		String commandParameters = "movie=%d customer=%d stars=%d".formatted(
				command.movieId().value(), command.customerId().value(), command.stars());
		AtomicReference<MovieRatingId> movieRatingId = new AtomicReference<>();
		commandExecution.execute("RateMovie", commandParameters, () -> movieRatingId.set(rateAndStore(command)));
		return movieRatingId.get();
	}

	private MovieRatingId rateAndStore(RateMovieCommand command) {
		if (!customerRepository.exists(command.customerId())) {
			throw new NotFoundException("Customer", command.customerId().value());
		}
		if (!movieRatingEligibility.movieExists(command.movieId())) {
			throw new NotFoundException("Movie", command.movieId().value());
		}
		if (!movieRatingEligibility.hasConfirmedPurchase(command.customerId(), command.movieId())) {
			throw new MovieNotWatchedException(command.customerId(), command.movieId());
		}
		Instant currentTime = clock.instant();
		if (!movieRatingEligibility.hasStartedScreening(command.customerId(), command.movieId(), currentTime)) {
			throw new ScreeningNotStartedException(command.customerId(), command.movieId());
		}
		MovieRating movieRating = movieRatingRepository
				.findByMovieIdAndCustomerId(command.movieId(), command.customerId())
				.map(storedMovieRating -> {
					storedMovieRating.changeStars(command.stars(), currentTime);
					return storedMovieRating;
				})
				.orElseGet(() -> MovieRating.rate(
						MovieRatingId.generate(), command.movieId(), command.customerId(), command.stars(), currentTime));
		CorrelationContext.replaceWith(movieRating.id().value().toString());
		movieRatingRepository.save(movieRating);
		domainEventPublisher.publish(movieRating.releaseRegisteredEvents());
		return movieRating.id();
	}

}
