package dev.jpap.cinema_booking_cqrs.integration;

import dev.jpap.cinema_booking_cqrs.domain.screening.ScreeningId;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

final class TestPurchases {

	private static final String INSERT_PURCHASE = """
			insert into ticket_purchase (id, customer_id, screening_id, total, status, purchased_at)
			values (:id, :customerId, :screeningId, :total, :status, :purchasedAt)
			""";

	private TestPurchases() {
	}

	static UUID confirmPurchase(JdbcClient jdbcClient, ScreeningId screeningId, long customerId) {
		return insertPurchase(jdbcClient, screeningId, customerId, "CONFIRMED");
	}

	static UUID insertPurchase(JdbcClient jdbcClient, ScreeningId screeningId, long customerId, String status) {
		UUID ticketPurchaseId = UUID.randomUUID();
		jdbcClient.sql(INSERT_PURCHASE)
				.param("id", ticketPurchaseId)
				.param("customerId", customerId)
				.param("screeningId", screeningId.value())
				.param("total", new BigDecimal("12.00"))
				.param("status", status)
				.param("purchasedAt", Instant.now().minusSeconds(3600).atOffset(ZoneOffset.UTC))
				.update();
		return ticketPurchaseId;
	}

}
