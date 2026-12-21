package dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.eventual;

import dev.jpap.cinema_booking_cqrs.domain.event.MovieRated;
import dev.jpap.cinema_booking_cqrs.domain.event.TicketPurchaseCancelled;
import dev.jpap.cinema_booking_cqrs.domain.event.TicketsPurchased;
import dev.jpap.cinema_booking_cqrs.domain.shared.DomainEvent;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

record DomainEventEnvelope(
		UUID eventId,
		String eventType,
		Instant occurredAt,
		String aggregateId,
		String correlationId,
		JsonNode payload) {

	private static final Map<String, Class<? extends DomainEvent>> EVENT_CLASSES_BY_TYPE = Map.of(
			TicketsPurchased.class.getSimpleName(), TicketsPurchased.class,
			TicketPurchaseCancelled.class.getSimpleName(), TicketPurchaseCancelled.class,
			MovieRated.class.getSimpleName(), MovieRated.class);

	static DomainEventEnvelope wrap(DomainEvent event, String correlationId, JsonMapper jsonMapper) {
		return new DomainEventEnvelope(
				event.eventId(),
				event.getClass().getSimpleName(),
				event.occurredAt(),
				event.aggregateId(),
				correlationId,
				jsonMapper.valueToTree(event));
	}

	DomainEvent unwrap(JsonMapper jsonMapper) {
		Class<? extends DomainEvent> eventClass = EVENT_CLASSES_BY_TYPE.get(eventType);
		if (eventClass == null) {
			throw new IllegalArgumentException("Unknown event type " + eventType);
		}
		return jsonMapper.treeToValue(payload, eventClass);
	}

	static String messageKey(DomainEvent event) {
		return switch (event) {
			case TicketsPurchased purchased -> Long.toString(purchased.screeningId().value());
			case TicketPurchaseCancelled cancelled -> Long.toString(cancelled.screeningId().value());
			case MovieRated rated -> Long.toString(rated.movieId().value());
			default -> throw new IllegalArgumentException("Unsupported event " + event.getClass().getSimpleName());
		};
	}

}
