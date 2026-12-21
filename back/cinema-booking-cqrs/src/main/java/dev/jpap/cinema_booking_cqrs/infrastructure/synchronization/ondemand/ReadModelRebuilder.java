package dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.ondemand;

import dev.jpap.cinema_booking_cqrs.application.query.CinemaComplexView;
import dev.jpap.cinema_booking_cqrs.application.query.CustomerTicketView;
import dev.jpap.cinema_booking_cqrs.application.query.MovieShowtimesView;
import dev.jpap.cinema_booking_cqrs.application.query.ScreeningShowtimeView;
import dev.jpap.cinema_booking_cqrs.application.query.ShowtimesView;
import dev.jpap.cinema_booking_cqrs.domain.catalog.ScreeningFormat;
import dev.jpap.cinema_booking_cqrs.infrastructure.readmodel.MovieRatingEntry;
import dev.jpap.cinema_booking_cqrs.infrastructure.readmodel.MovieRatingSummaries;
import dev.jpap.cinema_booking_cqrs.infrastructure.readmodel.ReadModelKeys;
import dev.jpap.cinema_booking_cqrs.infrastructure.readmodel.SeatMapLayout;
import dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.scheduled.BoxOfficeReportScheduledJob;
import dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.scheduled.TopRatedMoviesScheduledJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Component
public class ReadModelRebuilder {

	private static final Logger JOB_LOGGER = LoggerFactory.getLogger("cinema.JOB");
	private static final ScanOptions EVERY_KEY =
			ScanOptions.scanOptions().match(ReadModelKeys.EVERY_KEY_PATTERN).count(500).build();

	private static final String ALL_CINEMA_COMPLEXES = """
			select id, name, city, address
			from cinema_complex
			order by city, name
			""";

	private static final String ALL_SCREENINGS = """
			select screening.id as screening_id,
			       movie.id as movie_id,
			       movie.title as movie_title,
			       movie.duration_in_minutes,
			       movie.age_rating,
			       cinema_complex.id as cinema_complex_id,
			       cinema_complex.name as cinema_complex_name,
			       auditorium.name as auditorium_name,
			       auditorium.screening_format,
			       auditorium.row_count,
			       auditorium.seats_per_row,
			       screening.starts_at,
			       array(select seat_code
			             from screening_sold_seat
			             where screening_sold_seat.screening_id = screening.id) as taken_seats
			from screening
			join movie on movie.id = screening.movie_id
			join auditorium on auditorium.id = screening.auditorium_id
			join cinema_complex on cinema_complex.id = auditorium.cinema_complex_id
			order by movie.title, screening.starts_at, auditorium.name
			""";

	private static final String ALL_CUSTOMER_TICKETS = """
			select ticket_purchase.customer_id,
			       ticket_purchase.id as ticket_purchase_id,
			       ticket_purchase.status,
			       movie.title as movie_title,
			       cinema_complex.name as cinema_complex_name,
			       auditorium.name as auditorium_name,
			       auditorium.screening_format,
			       screening.starts_at,
			       array(select seat_code
			             from ticket_purchase_seat
			             where ticket_purchase_seat.ticket_purchase_id = ticket_purchase.id
			             order by left(seat_code, 1), cast(substring(seat_code from 2) as integer)) as seat_codes,
			       ticket_purchase.total,
			       ticket_purchase.purchased_at
			from ticket_purchase
			join screening on screening.id = ticket_purchase.screening_id
			join movie on movie.id = screening.movie_id
			join auditorium on auditorium.id = screening.auditorium_id
			join cinema_complex on cinema_complex.id = auditorium.cinema_complex_id
			""";

	private static final String ALL_MOVIE_RATINGS = """
			select movie_id, customer_id, stars, rated_at
			from movie_rating
			order by movie_id, customer_id
			""";

	private final JdbcClient jdbcClient;
	private final StringRedisTemplate stringRedisTemplate;
	private final JsonMapper jsonMapper;
	private final ZoneId timeZone;
	private final BoxOfficeReportScheduledJob boxOfficeReportScheduledJob;
	private final TopRatedMoviesScheduledJob topRatedMoviesScheduledJob;

	ReadModelRebuilder(
			JdbcClient jdbcClient,
			StringRedisTemplate stringRedisTemplate,
			JsonMapper jsonMapper,
			ZoneId timeZone,
			BoxOfficeReportScheduledJob boxOfficeReportScheduledJob,
			TopRatedMoviesScheduledJob topRatedMoviesScheduledJob) {
		this.jdbcClient = jdbcClient;
		this.stringRedisTemplate = stringRedisTemplate;
		this.jsonMapper = jsonMapper;
		this.timeZone = timeZone;
		this.boxOfficeReportScheduledJob = boxOfficeReportScheduledJob;
		this.topRatedMoviesScheduledJob = topRatedMoviesScheduledJob;
	}

	public ReadModelRebuildSummary rebuild() {
		long startedAtNanoseconds = System.nanoTime();
		List<CinemaComplexView> cinemaComplexes =
				jdbcClient.sql(ALL_CINEMA_COMPLEXES).query(ReadModelRebuilder::readCinemaComplex).list();
		List<ScreeningRow> screenings = jdbcClient.sql(ALL_SCREENINGS).query(this::readScreening).list();
		List<CustomerTicketRow> customerTickets =
				jdbcClient.sql(ALL_CUSTOMER_TICKETS).query(ReadModelRebuilder::readCustomerTicket).list();
		List<MovieRatingRow> movieRatings =
				jdbcClient.sql(ALL_MOVIE_RATINGS).query(ReadModelRebuilder::readMovieRating).list();

		deleteEveryKey();
		Map<String, String> jsonByKey = new HashMap<>();
		jsonByKey.put(ReadModelKeys.CINEMA_COMPLEXES, jsonMapper.writeValueAsString(cinemaComplexes));
		screenings.forEach(screening -> jsonByKey.put(
				ReadModelKeys.seatMapLayout(screening.layout().screeningId()),
				jsonMapper.writeValueAsString(screening.layout())));
		composeShowtimes(screenings).forEach(showtimes -> jsonByKey.put(
				ReadModelKeys.showtimes(showtimes.cinemaComplexId(), showtimes.date()),
				jsonMapper.writeValueAsString(showtimes)));
		Map<Long, Map<String, MovieRatingEntry>> ratingsByMovie = new LinkedHashMap<>();
		movieRatings.forEach(movieRating -> ratingsByMovie
				.computeIfAbsent(movieRating.movieId(), movieId -> new LinkedHashMap<>())
				.put(Long.toString(movieRating.customerId()), movieRating.entry()));
		ratingsByMovie.forEach((movieId, ratings) -> jsonByKey.put(
				ReadModelKeys.movieRatingSummary(movieId),
				jsonMapper.writeValueAsString(MovieRatingSummaries.summarize(movieId, ratings.values()))));
		stringRedisTemplate.opsForValue().multiSet(jsonByKey);
		screenings.stream()
				.filter(screening -> !screening.takenSeats().isEmpty())
				.forEach(screening -> stringRedisTemplate.opsForSet().add(
						ReadModelKeys.takenSeats(screening.layout().screeningId()),
						screening.takenSeats().toArray(String[]::new)));
		ratingsByMovie.forEach((movieId, ratings) -> stringRedisTemplate.opsForHash().putAll(
				ReadModelKeys.movieRatings(movieId),
				ratings.entrySet().stream().collect(Collectors.toMap(
						Map.Entry::getKey,
						entry -> jsonMapper.writeValueAsString(entry.getValue())))));
		customerTickets.forEach(customerTicket -> stringRedisTemplate.opsForHash().put(
				ReadModelKeys.customerTickets(customerTicket.customerId()),
				customerTicket.ticket().ticketPurchaseId().toString(),
				jsonMapper.writeValueAsString(customerTicket.ticket())));
		boxOfficeReportScheduledJob.updateTodayReport();
		topRatedMoviesScheduledJob.updateTopRatedMovies();

		ReadModelRebuildSummary summary = new ReadModelRebuildSummary(
				findEveryKey().size(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNanoseconds));
		JOB_LOGGER.info("ReadModelRebuild keys={} total={}ms", summary.keyCount(), summary.totalMilliseconds());
		return summary;
	}

	private List<ShowtimesView> composeShowtimes(List<ScreeningRow> screenings) {
		return screenings.stream()
				.collect(Collectors.groupingBy(
						screening -> ReadModelKeys.showtimes(screening.cinemaComplexId(), screening.date()),
						LinkedHashMap::new,
						Collectors.toList()))
				.values().stream()
				.map(ReadModelRebuilder::composeShowtimesOfOneDay)
				.toList();
	}

	private static ShowtimesView composeShowtimesOfOneDay(List<ScreeningRow> screeningsOfOneDay) {
		ScreeningRow anyScreening = screeningsOfOneDay.getFirst();
		List<MovieShowtimesView> movies = screeningsOfOneDay.stream()
				.collect(Collectors.groupingBy(ScreeningRow::movieId, LinkedHashMap::new, Collectors.toList()))
				.values().stream()
				.map(screeningsOfOneMovie -> {
					ScreeningRow movie = screeningsOfOneMovie.getFirst();
					return new MovieShowtimesView(
							movie.movieId(),
							movie.layout().movieTitle(),
							movie.durationInMinutes(),
							movie.ageRating(),
							BigDecimal.ZERO.setScale(2),
							0,
							screeningsOfOneMovie.stream().map(ScreeningRow::toShowtime).toList());
				})
				.toList();
		return new ShowtimesView(anyScreening.cinemaComplexId(), anyScreening.date(), movies);
	}

	private void deleteEveryKey() {
		Set<String> keys = findEveryKey();
		if (!keys.isEmpty()) {
			stringRedisTemplate.delete(keys);
		}
	}

	private Set<String> findEveryKey() {
		try (Cursor<String> keys = stringRedisTemplate.scan(EVERY_KEY)) {
			return keys.stream().collect(Collectors.toSet());
		}
	}

	private static CinemaComplexView readCinemaComplex(ResultSet resultSet, int rowNumber) throws SQLException {
		return new CinemaComplexView(
				resultSet.getLong("id"),
				resultSet.getString("name"),
				resultSet.getString("city"),
				resultSet.getString("address"));
	}

	private ScreeningRow readScreening(ResultSet resultSet, int rowNumber) throws SQLException {
		String screeningFormat = resultSet.getString("screening_format");
		Instant startsAt = readInstant(resultSet, "starts_at");
		return new ScreeningRow(
				resultSet.getLong("movie_id"),
				resultSet.getInt("duration_in_minutes"),
				resultSet.getString("age_rating"),
				resultSet.getLong("cinema_complex_id"),
				LocalDate.ofInstant(startsAt, timeZone),
				new SeatMapLayout(
						resultSet.getLong("screening_id"),
						resultSet.getString("movie_title"),
						resultSet.getString("cinema_complex_name"),
						resultSet.getString("auditorium_name"),
						screeningFormat,
						startsAt,
						ScreeningFormat.valueOf(screeningFormat).basePrice().amount(),
						resultSet.getInt("row_count"),
						resultSet.getInt("seats_per_row")),
				readTexts(resultSet, "taken_seats"));
	}

	private static CustomerTicketRow readCustomerTicket(ResultSet resultSet, int rowNumber) throws SQLException {
		return new CustomerTicketRow(
				resultSet.getLong("customer_id"),
				new CustomerTicketView(
						resultSet.getObject("ticket_purchase_id", UUID.class),
						resultSet.getString("status"),
						resultSet.getString("movie_title"),
						resultSet.getString("cinema_complex_name"),
						resultSet.getString("auditorium_name"),
						resultSet.getString("screening_format"),
						readInstant(resultSet, "starts_at"),
						readTexts(resultSet, "seat_codes"),
						resultSet.getBigDecimal("total"),
						readInstant(resultSet, "purchased_at")));
	}

	private static MovieRatingRow readMovieRating(ResultSet resultSet, int rowNumber) throws SQLException {
		return new MovieRatingRow(
				resultSet.getLong("movie_id"),
				resultSet.getLong("customer_id"),
				new MovieRatingEntry(resultSet.getInt("stars"), readInstant(resultSet, "rated_at")));
	}

	private static Instant readInstant(ResultSet resultSet, String columnName) throws SQLException {
		return resultSet.getObject(columnName, OffsetDateTime.class).toInstant();
	}

	private static List<String> readTexts(ResultSet resultSet, String columnName) throws SQLException {
		return List.of((String[]) resultSet.getArray(columnName).getArray());
	}

	private record ScreeningRow(
			long movieId,
			int durationInMinutes,
			String ageRating,
			long cinemaComplexId,
			LocalDate date,
			SeatMapLayout layout,
			List<String> takenSeats) {

		ScreeningShowtimeView toShowtime() {
			int totalSeats = layout.rowCount() * layout.seatsPerRow();
			return new ScreeningShowtimeView(
					layout.screeningId(),
					layout.auditoriumName(),
					layout.screeningFormat(),
					layout.startsAt(),
					layout.seatPrice(),
					totalSeats - takenSeats.size(),
					totalSeats);
		}

	}

	private record CustomerTicketRow(long customerId, CustomerTicketView ticket) {
	}

	private record MovieRatingRow(long movieId, long customerId, MovieRatingEntry entry) {
	}

}
