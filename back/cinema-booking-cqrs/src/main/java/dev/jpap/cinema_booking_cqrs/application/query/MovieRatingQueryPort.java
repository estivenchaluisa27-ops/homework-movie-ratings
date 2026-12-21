package dev.jpap.cinema_booking_cqrs.application.query;

import java.util.List;

public interface MovieRatingQueryPort {

	MovieRatingSummaryView findRatingSummary(long movieId);

	List<TopRatedMovieView> findTopRatedMovies();

}
