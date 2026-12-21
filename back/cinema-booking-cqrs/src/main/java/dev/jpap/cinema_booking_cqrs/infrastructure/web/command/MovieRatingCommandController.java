package dev.jpap.cinema_booking_cqrs.infrastructure.web.command;

import dev.jpap.cinema_booking_cqrs.application.command.RateMovieCommand;
import dev.jpap.cinema_booking_cqrs.application.command.RateMovieCommandHandler;
import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;
import dev.jpap.cinema_booking_cqrs.domain.rating.MovieRatingId;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/movie-ratings")
class MovieRatingCommandController {

	private final RateMovieCommandHandler rateMovieCommandHandler;

	MovieRatingCommandController(RateMovieCommandHandler rateMovieCommandHandler) {
		this.rateMovieCommandHandler = rateMovieCommandHandler;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	MovieRatingResponse rateMovie(@Valid @RequestBody RateMovieRequest request) {
		MovieRatingId movieRatingId = rateMovieCommandHandler.rateMovie(new RateMovieCommand(
				new MovieId(request.movieId()), new CustomerId(request.customerId()), request.stars()));
		return new MovieRatingResponse(movieRatingId.value());
	}

}
