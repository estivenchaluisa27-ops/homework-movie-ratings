package dev.jpap.cinema_booking_cqrs.infrastructure.web.query;

import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingQueryPort;
import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingSummaryView;
import dev.jpap.cinema_booking_cqrs.application.query.TopRatedMovieView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
class MovieRatingQueryController {

	private final MovieRatingQueryPort movieRatingQueryPort;

	MovieRatingQueryController(MovieRatingQueryPort movieRatingQueryPort) {
		this.movieRatingQueryPort = movieRatingQueryPort;
	}

	@GetMapping("/api/movies/{movieId}/rating")
	MovieRatingSummaryView findRatingSummary(@PathVariable long movieId) {
		return movieRatingQueryPort.findRatingSummary(movieId);
	}

	@GetMapping("/api/top-rated-movies")
	List<TopRatedMovieView> findTopRatedMovies() {
		return movieRatingQueryPort.findTopRatedMovies();
	}

}
