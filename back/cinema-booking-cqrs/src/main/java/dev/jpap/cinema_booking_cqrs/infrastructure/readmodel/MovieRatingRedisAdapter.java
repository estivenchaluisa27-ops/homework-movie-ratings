package dev.jpap.cinema_booking_cqrs.infrastructure.readmodel;

import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingQueryPort;
import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingSummaryView;
import dev.jpap.cinema_booking_cqrs.application.query.TopRatedMovieView;
import dev.jpap.cinema_booking_cqrs.infrastructure.logging.QueryExecutionLogger;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;

@Repository
class MovieRatingRedisAdapter implements MovieRatingQueryPort {

	private static final BigDecimal NO_AVERAGE = BigDecimal.ZERO.setScale(2);

	private final StringRedisTemplate stringRedisTemplate;
	private final JsonMapper jsonMapper;
	private final QueryExecutionLogger queryExecutionLogger;

	MovieRatingRedisAdapter(
			StringRedisTemplate stringRedisTemplate,
			JsonMapper jsonMapper,
			QueryExecutionLogger queryExecutionLogger) {
		this.stringRedisTemplate = stringRedisTemplate;
		this.jsonMapper = jsonMapper;
		this.queryExecutionLogger = queryExecutionLogger;
	}

	@Override
	public MovieRatingSummaryView findRatingSummary(long movieId) {
		return queryExecutionLogger.measure(
				"MovieRatingSummary movie=" + movieId, "redis", () -> readSummary(movieId));
	}

	@Override
	public List<TopRatedMovieView> findTopRatedMovies() {
		return queryExecutionLogger.measure("TopRatedMovies", "redis", this::readTopRatedMovies);
	}

	private MovieRatingSummaryView readSummary(long movieId) {
		String summaryJson = stringRedisTemplate.opsForValue().get(ReadModelKeys.movieRatingSummary(movieId));
		if (summaryJson == null) {
			return new MovieRatingSummaryView(movieId, NO_AVERAGE, 0);
		}
		return jsonMapper.readValue(summaryJson, MovieRatingSummaryView.class);
	}

	private List<TopRatedMovieView> readTopRatedMovies() {
		String rankingJson = stringRedisTemplate.opsForValue().get(ReadModelKeys.TOP_RATED_MOVIES);
		if (rankingJson == null) {
			return List.of();
		}
		return jsonMapper.readValue(rankingJson, TopRatedMoviesView.class).movies();
	}

}
