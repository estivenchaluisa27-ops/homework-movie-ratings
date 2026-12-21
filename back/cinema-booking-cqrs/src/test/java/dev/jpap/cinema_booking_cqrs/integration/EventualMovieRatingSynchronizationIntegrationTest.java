package dev.jpap.cinema_booking_cqrs.integration;

import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingQueryPort;
import dev.jpap.cinema_booking_cqrs.application.query.MovieRatingSummaryView;
import dev.jpap.cinema_booking_cqrs.domain.screening.ScreeningId;
import dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.ondemand.ReadModelRebuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest(properties = {
		"cinema.synchronization.mode=EVENTUAL",
		"cinema.synchronization.eventual.artificial-delay=700ms"
})
@AutoConfigureMockMvc
class EventualMovieRatingSynchronizationIntegrationTest {

	private static final long MOVIE_ID = 4;
	private static final long VIP_AUDITORIUM_ID = 6;
	private static final long CUSTOMER_ID = 5;
	private static final Duration PROJECTION_TIMEOUT = Duration.ofSeconds(30);

	@Autowired
	private MockMvcTester mockMvcTester;
	@Autowired
	private JdbcClient jdbcClient;
	@Autowired
	private ReadModelRebuilder readModelRebuilder;
	@Autowired
	private MovieRatingQueryPort movieRatingQueryPort;

	@Test
	void shouldProjectRatingAndReplacementAfterTheCommandHasFinished() {
		jdbcClient.sql("delete from movie_rating").update();
		ScreeningId screeningId = TestScreenings.insertScreening(
				jdbcClient, MOVIE_ID, VIP_AUDITORIUM_ID, Instant.now().minus(Duration.ofHours(2)));
		TestPurchases.confirmPurchase(jdbcClient, screeningId, CUSTOMER_ID);
		readModelRebuilder.rebuild();

		assertThat(postRating(5)).hasStatus(HttpStatus.CREATED);

		assertThat(movieRatingQueryPort.findRatingSummary(MOVIE_ID).ratingCount()).isZero();
		assertThat(storedStars()).isEqualTo(5);
		await().atMost(PROJECTION_TIMEOUT).until(() -> movieRatingQueryPort.findRatingSummary(MOVIE_ID).ratingCount() == 1);
		assertSummary("5.00", 1);

		assertThat(postRating(3)).hasStatus(HttpStatus.CREATED);

		assertSummary("5.00", 1);
		assertThat(storedStars()).isEqualTo(3);
		await().atMost(PROJECTION_TIMEOUT).until(() -> summaryOf().average().compareTo(new BigDecimal("3.00")) == 0);
		assertSummary("3.00", 1);
	}

	private MvcTestResult postRating(int stars) {
		return mockMvcTester.post().uri("/api/movie-ratings")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"movieId\": %d, \"customerId\": %d, \"stars\": %d}"
						.formatted(MOVIE_ID, CUSTOMER_ID, stars))
				.exchange();
	}

	private int storedStars() {
		return jdbcClient.sql("select stars from movie_rating where movie_id = :movieId and customer_id = :customerId")
				.param("movieId", MOVIE_ID)
				.param("customerId", CUSTOMER_ID)
				.query(Integer.class)
				.single();
	}

	private MovieRatingSummaryView summaryOf() {
		return movieRatingQueryPort.findRatingSummary(MOVIE_ID);
	}

	private void assertSummary(String expectedAverage, int expectedRatingCount) {
		MovieRatingSummaryView summary = summaryOf();
		assertThat(summary.average()).isEqualByComparingTo(expectedAverage);
		assertThat(summary.ratingCount()).isEqualTo(expectedRatingCount);
	}

}
