package dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.scheduled;

import dev.jpap.cinema_booking_cqrs.application.query.TopRatedMovieView;
import dev.jpap.cinema_booking_cqrs.infrastructure.readmodel.ReadModelKeys;
import dev.jpap.cinema_booking_cqrs.infrastructure.readmodel.TopRatedMoviesView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

@Component
public class TopRatedMoviesScheduledJob {

	private static final Logger JOB_LOGGER = LoggerFactory.getLogger("cinema.JOB");

	private static final String TOP_RATED_MOVIES = """
			select movie.id as movie_id,
			       movie.title,
			       round(avg(movie_rating.stars), 2) as average,
			       count(*) as rating_count
			from movie_rating
			join movie on movie.id = movie_rating.movie_id
			group by movie.id, movie.title
			order by average desc, rating_count desc, movie.id
			""";

	private final JdbcClient jdbcClient;
	private final StringRedisTemplate stringRedisTemplate;
	private final JsonMapper jsonMapper;
	private final Clock clock;

	TopRatedMoviesScheduledJob(
			JdbcClient jdbcClient,
			StringRedisTemplate stringRedisTemplate,
			JsonMapper jsonMapper,
			Clock clock) {
		this.jdbcClient = jdbcClient;
		this.stringRedisTemplate = stringRedisTemplate;
		this.jsonMapper = jsonMapper;
		this.clock = clock;
	}

	@Scheduled(cron = "${cinema.synchronization.movie-rating-ranking.cron}")
	void updateRankingOnSchedule() {
		try {
			updateTopRatedMovies();
		} catch (DataAccessException exception) {
			JOB_LOGGER.error("TopRatedMovies failed cause={}", exception.getClass().getSimpleName());
		}
	}

	public void updateTopRatedMovies() {
		long startedAtNanoseconds = System.nanoTime();
		List<MovieScore> movieScores = jdbcClient.sql(TOP_RATED_MOVIES)
				.query(TopRatedMoviesScheduledJob::readMovieScore)
				.list();
		List<TopRatedMovieView> movies = IntStream.range(0, movieScores.size())
				.mapToObj(index -> movieScores.get(index).toView(index + 1))
				.toList();
		stringRedisTemplate.opsForValue().set(
				ReadModelKeys.TOP_RATED_MOVIES,
				jsonMapper.writeValueAsString(new TopRatedMoviesView(clock.instant(), movies)));
		JOB_LOGGER.info("TopRatedMovies movies={} total={}ms",
				movies.size(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNanoseconds));
	}

	private static MovieScore readMovieScore(ResultSet resultSet, int rowNumber) throws SQLException {
		return new MovieScore(
				resultSet.getLong("movie_id"),
				resultSet.getString("title"),
				resultSet.getBigDecimal("average"),
				resultSet.getInt("rating_count"));
	}

	private record MovieScore(long movieId, String title, BigDecimal average, int ratingCount) {

		TopRatedMovieView toView(int position) {
			return new TopRatedMovieView(position, movieId, title, average, ratingCount);
		}

	}

}
