package dev.jpap.cinema_booking_cqrs.infrastructure.synchronization.eventual;

import dev.jpap.cinema_booking_cqrs.domain.catalog.MovieId;
import dev.jpap.cinema_booking_cqrs.domain.event.MovieRated;
import dev.jpap.cinema_booking_cqrs.domain.event.TicketPurchaseCancelled;
import dev.jpap.cinema_booking_cqrs.domain.event.TicketsPurchased;
import dev.jpap.cinema_booking_cqrs.domain.purchase.CustomerId;
import dev.jpap.cinema_booking_cqrs.domain.purchase.TicketPurchaseId;
import dev.jpap.cinema_booking_cqrs.domain.rating.MovieRatingId;
import dev.jpap.cinema_booking_cqrs.domain.screening.ScreeningId;
import dev.jpap.cinema_booking_cqrs.domain.screening.SeatCode;
import dev.jpap.cinema_booking_cqrs.domain.shared.Money;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DomainEventEnvelopeTest {

	@Test
	void shouldKeyMovieRatedEventsByMovieId() {
		MovieRated rated = new MovieRated(
				UUID.randomUUID(), Instant.now(), MovieRatingId.generate(), new MovieId(7), new CustomerId(3), 5);

		assertThat(DomainEventEnvelope.messageKey(rated)).isEqualTo("7");
	}

	@Test
	void shouldKeepKeyingPurchaseEventsByScreeningId() {
		TicketPurchaseId ticketPurchaseId = TicketPurchaseId.generate();
		TicketsPurchased purchased = new TicketsPurchased(
				UUID.randomUUID(), Instant.now(), ticketPurchaseId, new ScreeningId(1000), new CustomerId(3),
				List.of(SeatCode.parse("A1")), Money.usd("12.00"));
		TicketPurchaseCancelled cancelled = new TicketPurchaseCancelled(
				UUID.randomUUID(), Instant.now(), ticketPurchaseId, new ScreeningId(1000), new CustomerId(3),
				List.of(SeatCode.parse("A1")));

		assertThat(DomainEventEnvelope.messageKey(purchased)).isEqualTo("1000");
		assertThat(DomainEventEnvelope.messageKey(cancelled)).isEqualTo("1000");
	}

}
