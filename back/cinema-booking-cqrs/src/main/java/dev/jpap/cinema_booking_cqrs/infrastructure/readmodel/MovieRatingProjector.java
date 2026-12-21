package dev.jpap.cinema_booking_cqrs.infrastructure.readmodel;

import dev.jpap.cinema_booking_cqrs.application.projection.ReadModelProjector;
import dev.jpap.cinema_booking_cqrs.domain.event.MovieRated;
import dev.jpap.cinema_booking_cqrs.domain.shared.DomainEvent;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

@Component
class MovieRatingProjector implements ReadModelProjector {

	private final StringRedisTemplate stringRedisTemplate;
	private final JsonMapper jsonMapper;

	MovieRatingProjector(StringRedisTemplate stringRedisTemplate, JsonMapper jsonMapper) {
		this.stringRedisTemplate = stringRedisTemplate;
		this.jsonMapper = jsonMapper;
	}

	@Override
	public boolean isInterestedIn(DomainEvent event) {
		return event instanceof MovieRated;
	}

	@Override
	public void project(DomainEvent event) {
		if (event instanceof MovieRated rated) {
			projectRated(rated);
			return;
		}
		throw new IllegalArgumentException("Unsupported event " + event.getClass().getSimpleName());
	}

	private void projectRated(MovieRated rated) {
		long movieId = rated.movieId().value();
		String ratingsKey = ReadModelKeys.movieRatings(movieId);
		String customerId = Long.toString(rated.customerId().value());
		String storedRatingJson = stringRedisTemplate.<String, String>opsForHash().get(ratingsKey, customerId);
		if (storedRatingJson != null) {
			MovieRatingEntry storedRating = jsonMapper.readValue(storedRatingJson, MovieRatingEntry.class);
			if (!rated.occurredAt().isAfter(storedRating.ratedAt())) {
				return;
			}
		}
		stringRedisTemplate.opsForHash().put(
				ratingsKey,
				customerId,
				jsonMapper.writeValueAsString(new MovieRatingEntry(rated.stars(), rated.occurredAt())));
		Map<Object, Object> storedRatings = stringRedisTemplate.opsForHash().entries(ratingsKey);
		List<MovieRatingEntry> movieRatings = storedRatings.values().stream()
				.map(storedJson -> jsonMapper.readValue((String) storedJson, MovieRatingEntry.class))
				.toList();
		stringRedisTemplate.opsForValue().set(
				ReadModelKeys.movieRatingSummary(movieId),
				jsonMapper.writeValueAsString(MovieRatingSummaries.summarize(movieId, movieRatings)));
	}

}
