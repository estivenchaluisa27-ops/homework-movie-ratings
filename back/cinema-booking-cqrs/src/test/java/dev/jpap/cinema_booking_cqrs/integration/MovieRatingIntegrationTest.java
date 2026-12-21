package dev.jpap.cinema_booking_cqrs.integration;

import dev.jpap.cinema_booking_cqrs.application.projection.ProjectionDispatcher;
import dev.jpap.cinema_booking_cqrs.application.projection.SynchronizationMode;
import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingQueryPort;
import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingSummaryView;
import dev.jpap.cinema_booking_cqrs.application.query.TopRatedMovieView;
import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.event.MovieRated;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;
import dev.jpap.cinema_booking_cqrs.domain.rating.MovieRatingId;
import dev.jpap.cinema_booking_cqrs.domain.screening.ScreeningId;
import dev.jpap.cinema_booking_cqrs.infrastructure.readmodel.ReadModelKeys;
import dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.ondemand.ReadModelRebuildSummary;
import dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.ondemand.ReadModelRebuilder;
import dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.scheduled.TopRatedMoviesScheduledJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
class MovieRatingIntegrationTest {

	private static final long MOVIE_ID = 2;
	private static final long OTHER_MOVIE_ID = 3;
	private static final long VIP_AUDITORIUM_ID = 3;
	private static final long CUSTOMER_ID = 3;

	@Autowired
	private MockMvcTester mockMvcTester;
	@Autowired
	private JdbcClient jdbcClient;
	@Autowired
	private StringRedisTemplate stringRedisTemplate;
	@Autowired
	private JsonMapper jsonMapper;
	@Autowired
	private ProjectionDispatcher projectionDispatcher;
	@Autowired
	private ReadModelRebuilder readModelRebuilder;
	@Autowired
	private TopRatedMoviesScheduledJob topRatedMoviesScheduledJob;
	@Autowired
	private MovieRatingQueryPort movieRatingQueryPort;

	@BeforeEach
	void resetRatings() {
		jdbcClient.sql("delete from ticket_purchase_seat").update();
		jdbcClient.sql("delete from ticket_purchase").update();
		jdbcClient.sql("delete from movie_rating").update();
		readModelRebuilder.rebuild();
	}

	@Test
	void shouldRateWatchedMovieAndExposeSummaryFromRedis() {
		ScreeningId startedScreening = insertStartedScreening(MOVIE_ID);
		TestPurchases.confirmPurchase(jdbcClient, startedScreening, CUSTOMER_ID);

		MvcTestResult response = postRatingResult(MOVIE_ID, CUSTOMER_ID, 4);

		assertThat(response).hasStatus(HttpStatus.CREATED);
		assertThat(readMovieRatingId(response)).isNotNull();
		assertThat(jdbcClient.sql("select movie_id, customer_id, stars from movie_rating").query().singleRow())
				.containsEntry("movie_id", MOVIE_ID)
				.containsEntry("customer_id", CUSTOMER_ID)
				.containsEntry("stars", 4);
		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "4.00", 1);
		assertThat(mockMvcTester.get().uri("/api/movies/{movieId}/rating", MOVIE_ID))
				.hasStatus(HttpStatus.OK)
				.bodyJson().extractingPath("$.average").asNumber()
				.satisfies(average -> assertThat(average.doubleValue()).isEqualTo(4.0));
		assertThat(mockMvcTester.get().uri("/api/movies/{movieId}/rating", MOVIE_ID))
				.hasStatus(HttpStatus.OK)
				.bodyJson().extractingPath("$.ratingCount").asNumber()
				.satisfies(ratingCount -> assertThat(ratingCount.intValue()).isEqualTo(1));
	}

	@Test
	void shouldReplaceRatingWhenCustomerRatesAgain() {
		ScreeningId startedScreening = insertStartedScreening(MOVIE_ID);
		TestPurchases.confirmPurchase(jdbcClient, startedScreening, CUSTOMER_ID);

		UUID movieRatingId = rate(MOVIE_ID, CUSTOMER_ID, 2);
		UUID replacedMovieRatingId = rate(MOVIE_ID, CUSTOMER_ID, 5);

		assertThat(replacedMovieRatingId).isEqualTo(movieRatingId);
		assertThat(ratingRowCount()).isEqualTo(1);
		Map<String, Object> ratingRow = jdbcClient.sql(
						"select stars from movie_rating where movie_id = :movieId and customer_id = :customerId")
				.param("movieId", MOVIE_ID)
				.param("customerId", CUSTOMER_ID)
				.query()
				.singleRow();
		assertThat(((Number) ratingRow.get("stars")).intValue()).isEqualTo(5);
		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "5.00", 1);
		assertThat(stringRedisTemplate.opsForHash().entries(ReadModelKeys.movieRatings(MOVIE_ID)))
				.containsOnlyKeys(String.valueOf(CUSTOMER_ID));
	}

	@Test
	void shouldRejectCustomerWithoutConfirmedPurchase() {
		ScreeningId startedScreening = insertStartedScreening(MOVIE_ID);
		TestPurchases.confirmPurchase(jdbcClient, startedScreening, 1);
		TestPurchases.insertPurchase(jdbcClient, startedScreening, 2, "CANCELLED");
		ScreeningId otherMovieScreening = TestScreenings.insertScreening(
				jdbcClient, OTHER_MOVIE_ID, VIP_AUDITORIUM_ID, Instant.now().minus(Duration.ofHours(3)));
		TestPurchases.confirmPurchase(jdbcClient, otherMovieScreening, 3);

		assertRejectedWithRule(postRatingResult(MOVIE_ID, 2, 5), "MovieNotWatched");
		assertRejectedWithRule(postRatingResult(MOVIE_ID, 3, 5), "MovieNotWatched");
		assertRejectedWithRule(postRatingResult(MOVIE_ID, 4, 5), "MovieNotWatched");
		assertThat(ratingRowCount()).isZero();
		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "0.00", 0);
	}

	@Test
	void shouldRejectRatingBeforeTheScreeningStarts() {
		ScreeningId futureScreening = TestScreenings.insertScreening(
				jdbcClient, MOVIE_ID, VIP_AUDITORIUM_ID, Instant.now().plus(Duration.ofDays(1)));
		TestPurchases.confirmPurchase(jdbcClient, futureScreening, 1);

		assertRejectedWithRule(postRatingResult(MOVIE_ID, 1, 5), "ScreeningNotStarted");
		assertThat(ratingRowCount()).isZero();

		ScreeningId startedScreening = insertStartedScreening(MOVIE_ID);
		TestPurchases.confirmPurchase(jdbcClient, startedScreening, 1);

		assertThat(postRatingResult(MOVIE_ID, 1, 5)).hasStatus(HttpStatus.CREATED);
		assertThat(ratingRowCount()).isEqualTo(1);
	}

	@Test
	void shouldRejectStarsOutOfRange() {
		ScreeningId startedScreening = insertStartedScreening(MOVIE_ID);
		TestPurchases.confirmPurchase(jdbcClient, startedScreening, CUSTOMER_ID);

		assertRejectedWithRule(postRatingResult(MOVIE_ID, CUSTOMER_ID, 0), "InvalidRatingStars");
		assertRejectedWithRule(postRatingResult(MOVIE_ID, CUSTOMER_ID, 6), "InvalidRatingStars");
		assertThat(ratingRowCount()).isZero();

		assertThat(postRatingResult(MOVIE_ID, CUSTOMER_ID, 1)).hasStatus(HttpStatus.CREATED);
		assertThat(postRatingResult(MOVIE_ID, CUSTOMER_ID, 5)).hasStatus(HttpStatus.CREATED);
		assertThat(ratingRowCount()).isEqualTo(1);
	}

	@Test
	void shouldReturnNotFoundForUnknownMovieOrCustomer() {
		assertThat(postRatingResult(999, CUSTOMER_ID, 5)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(postRatingResult(MOVIE_ID, 999, 5)).hasStatus(HttpStatus.NOT_FOUND);
		assertThat(ratingRowCount()).isZero();
	}

	@Test
	void shouldServeRatingSummaryAndRankingOnlyFromRedis() {
		rateWithConfirmedPurchase(MOVIE_ID, 1, 5);
		rateWithConfirmedPurchase(MOVIE_ID, 2, 3);
		rateWithConfirmedPurchase(MOVIE_ID, 3, 4);
		topRatedMoviesScheduledJob.updateTopRatedMovies();
		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "4.00", 3);

		jdbcClient.sql("update movie_rating set stars = 1 where movie_id = :movieId")
				.param("movieId", MOVIE_ID)
				.update();
		assertThat(jdbcClient.sql("select round(avg(stars), 2) from movie_rating where movie_id = :movieId")
				.param("movieId", MOVIE_ID)
				.query(BigDecimal.class)
				.single()).isEqualByComparingTo("1.00");

		assertThat(mockMvcTester.get().uri("/api/movies/{movieId}/rating", MOVIE_ID))
				.hasStatus(HttpStatus.OK)
				.bodyJson().extractingPath("$.average").asNumber()
				.satisfies(average -> assertThat(average.doubleValue()).isEqualTo(4.0));
		assertThat(topRatedFromHttp()).singleElement().satisfies(topRated -> {
			assertThat(topRated.movieId()).isEqualTo(MOVIE_ID);
			assertThat(topRated.average()).isEqualByComparingTo("4.00");
			assertThat(topRated.ratingCount()).isEqualTo(3);
		});

		stringRedisTemplate.delete(List.of(
				ReadModelKeys.movieRatingSummary(MOVIE_ID), ReadModelKeys.TOP_RATED_MOVIES));

		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "0.00", 0);
		assertThat(topRatedFromHttp()).isEmpty();

		readModelRebuilder.rebuild();

		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "1.00", 3);
		assertThat(topRatedFromHttp()).singleElement().satisfies(topRated -> {
			assertThat(topRated.movieId()).isEqualTo(MOVIE_ID);
			assertThat(topRated.average()).isEqualByComparingTo("1.00");
		});
	}

	@Test
	void shouldRecalculateRankingFromPostgresWhenScheduledJobRuns() {
		rateWithConfirmedPurchase(2, 1, 5);
		rateWithConfirmedPurchase(2, 2, 5);
		rateWithConfirmedPurchase(2, 3, 4);
		rateWithConfirmedPurchase(3, 4, 4);
		rateWithConfirmedPurchase(3, 5, 4);
		rateWithConfirmedPurchase(1, 1, 5);

		stringRedisTemplate.opsForValue().set(
				ReadModelKeys.TOP_RATED_MOVIES, "{\"generatedAt\":\"2030-01-01T00:00:00Z\",\"movies\":[]}");
		assertThat(topRatedFromHttp()).isEmpty();

		topRatedMoviesScheduledJob.updateTopRatedMovies();

		List<MovieScore> expectedScores = expectedScoresFromPostgres();
		List<TopRatedMovieView> ranking = topRatedFromHttp();
		assertThat(expectedScores).hasSize(3);
		assertThat(ranking).hasSize(expectedScores.size());
		for (int position = 0; position < expectedScores.size(); position++) {
			MovieScore expected = expectedScores.get(position);
			TopRatedMovieView actual = ranking.get(position);
			assertThat(actual.position()).isEqualTo(position + 1);
			assertThat(actual.movieId()).isEqualTo(expected.movieId());
			assertThat(actual.average()).isEqualByComparingTo(expected.average());
			assertThat(actual.ratingCount()).isEqualTo(expected.ratingCount());
			assertThat(actual.title()).isEqualTo(titleOf(expected.movieId()));
		}
		assertThat(ranking).extracting(TopRatedMovieView::movieId).containsExactly(1L, 2L, 3L);
	}

	@Test
	void shouldRestoreMovieRatingReadModelsWhenRebuilt() {
		ScreeningId startedScreening = insertStartedScreening(MOVIE_ID);
		TestPurchases.confirmPurchase(jdbcClient, startedScreening, 1);
		TestPurchases.confirmPurchase(jdbcClient, startedScreening, 2);
		rate(MOVIE_ID, 1, 5);
		rate(MOVIE_ID, 2, 4);
		ReadModelRebuildSummary firstRebuild = readModelRebuilder.rebuild();

		stringRedisTemplate.delete(List.of(
				ReadModelKeys.movieRatings(MOVIE_ID),
				ReadModelKeys.movieRatingSummary(MOVIE_ID),
				ReadModelKeys.TOP_RATED_MOVIES));
		stringRedisTemplate.opsForValue().set(
				ReadModelKeys.movieRatingSummary(MOVIE_ID),
				"{\"movieId\":2,\"average\":1.00,\"ratingCount\":9}");
		assertThat(movieRatingQueryPort.findRatingSummary(MOVIE_ID).ratingCount()).isEqualTo(9);
		assertThat(topRatedFromHttp()).isEmpty();

		ReadModelRebuildSummary secondRebuild = readModelRebuilder.rebuild();

		assertThat(secondRebuild.keyCount()).isEqualTo(firstRebuild.keyCount()).isPositive();
		assertThat(stringRedisTemplate.opsForHash().size(ReadModelKeys.movieRatings(MOVIE_ID))).isEqualTo(2);
		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "4.50", 2);
		assertThat(topRatedFromHttp()).singleElement().satisfies(topRated -> {
			assertThat(topRated.position()).isEqualTo(1);
			assertThat(topRated.movieId()).isEqualTo(MOVIE_ID);
			assertThat(topRated.average()).isEqualByComparingTo("4.50");
			assertThat(topRated.ratingCount()).isEqualTo(2);
		});
	}

	@Test
	void shouldIgnoreDuplicateAndStaleMovieRatedEvents() {
		MovieRatingId movieRatingId = MovieRatingId.generate();
		Instant ratedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS).plusSeconds(1);
		MovieRated rated = new MovieRated(
				UUID.randomUUID(), ratedAt, movieRatingId, new MovieId(MOVIE_ID), new CustomerId(1), 5);

		projectionDispatcher.dispatch(rated, SynchronizationMode.IMMEDIATE);
		Map<Object, Object> storedAfterFirstProjection =
				stringRedisTemplate.opsForHash().entries(ReadModelKeys.movieRatings(MOVIE_ID));
		String summaryAfterFirstProjection =
				stringRedisTemplate.opsForValue().get(ReadModelKeys.movieRatingSummary(MOVIE_ID));
		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "5.00", 1);

		projectionDispatcher.dispatch(rated, SynchronizationMode.IMMEDIATE);

		assertThat(stringRedisTemplate.opsForHash().entries(ReadModelKeys.movieRatings(MOVIE_ID)))
				.isEqualTo(storedAfterFirstProjection);
		assertThat(stringRedisTemplate.opsForValue().get(ReadModelKeys.movieRatingSummary(MOVIE_ID)))
				.isEqualTo(summaryAfterFirstProjection);

		MovieRated stale = new MovieRated(
				UUID.randomUUID(), ratedAt.minusSeconds(30), MovieRatingId.generate(),
				new MovieId(MOVIE_ID), new CustomerId(1), 1);
		projectionDispatcher.dispatch(stale, SynchronizationMode.IMMEDIATE);

		assertThat(stringRedisTemplate.opsForHash().entries(ReadModelKeys.movieRatings(MOVIE_ID)))
				.isEqualTo(storedAfterFirstProjection);
		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "5.00", 1);

		MovieRated replacement = new MovieRated(
				UUID.randomUUID(), ratedAt.plusSeconds(1), movieRatingId, new MovieId(MOVIE_ID), new CustomerId(1), 3);
		projectionDispatcher.dispatch(replacement, SynchronizationMode.IMMEDIATE);

		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "3.00", 1);
		assertThat(stringRedisTemplate.opsForHash().entries(ReadModelKeys.movieRatings(MOVIE_ID))).hasSize(1);

		MovieRated secondCustomer = new MovieRated(
				UUID.randomUUID(), ratedAt.plusSeconds(2), MovieRatingId.generate(),
				new MovieId(MOVIE_ID), new CustomerId(2), 4);
		projectionDispatcher.dispatch(secondCustomer, SynchronizationMode.IMMEDIATE);

		assertSummary(movieRatingQueryPort.findRatingSummary(MOVIE_ID), MOVIE_ID, "3.50", 2);
	}

	private void rateWithConfirmedPurchase(long movieId, long customerId, int stars) {
		Instant startsAt = Instant.now().minus(Duration.ofHours(3)).truncatedTo(ChronoUnit.MILLIS)
				.minusSeconds(movieId * 100 + customerId);
		ScreeningId screeningId = TestScreenings.insertScreening(jdbcClient, movieId, VIP_AUDITORIUM_ID, startsAt);
		TestPurchases.confirmPurchase(jdbcClient, screeningId, customerId);
		rate(movieId, customerId, stars);
	}

	private ScreeningId insertStartedScreening(long movieId) {
		return TestScreenings.insertScreening(
				jdbcClient, movieId, VIP_AUDITORIUM_ID, Instant.now().minus(Duration.ofHours(3)));
	}

	private MvcTestResult postRatingResult(long movieId, long customerId, int stars) {
		return mockMvcTester.post().uri("/api/movie-ratings")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"movieId\": %d, \"customerId\": %d, \"stars\": %d}"
						.formatted(movieId, customerId, stars))
				.exchange();
	}

	private UUID rate(long movieId, long customerId, int stars) {
		MvcTestResult result = postRatingResult(movieId, customerId, stars);
		assertThat(result).hasStatus(HttpStatus.CREATED);
		return readMovieRatingId(result);
	}

	private UUID readMovieRatingId(MvcTestResult result) {
		return jsonMapper.readValue(
				new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8),
				MovieRatingResponseBody.class)
				.movieRatingId();
	}

	private static void assertRejectedWithRule(MvcTestResult result, String rule) {
		assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
				.bodyJson().extractingPath("$.rule").isEqualTo(rule);
	}

	private static void assertSummary(
			MovieRatingSummaryView summary, long movieId, String expectedAverage, int expectedRatingCount) {
		assertThat(summary.movieId()).isEqualTo(movieId);
		assertThat(summary.average()).isEqualByComparingTo(expectedAverage);
		assertThat(summary.ratingCount()).isEqualTo(expectedRatingCount);
	}

	private int ratingRowCount() {
		return jdbcClient.sql("select count(*) from movie_rating").query(Integer.class).single();
	}

	private List<TopRatedMovieView> topRatedFromHttp() {
		MvcTestResult result = mockMvcTester.get().uri("/api/top-rated-movies").exchange();
		assertThat(result).hasStatus(HttpStatus.OK);
		return List.of(jsonMapper.readValue(
				new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8),
				TopRatedMovieView[].class));
	}

	private List<MovieScore> expectedScoresFromPostgres() {
		return jdbcClient.sql("""
				select movie.id as movie_id,
				       round(avg(movie_rating.stars), 2) as average,
				       count(*) as rating_count
				from movie_rating
				join movie on movie.id = movie_rating.movie_id
				group by movie.id
				order by average desc, rating_count desc, movie.id
				""")
				.query((resultSet, rowNumber) -> new MovieScore(
						resultSet.getLong("movie_id"),
						resultSet.getBigDecimal("average"),
						resultSet.getInt("rating_count")))
				.list();
	}

	private String titleOf(long movieId) {
		return jdbcClient.sql("select title from movie where id = :movieId")
				.param("movieId", movieId)
				.query(String.class)
				.single();
	}

	private record MovieRatingResponseBody(UUID movieRatingId) {
	}

	private record MovieScore(long movieId, BigDecimal average, int ratingCount) {
	}

}
