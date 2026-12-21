package dev.jpap.cinema_booking_cqrs.application.query;

import java.math.BigDecimal;

public record MovieRatingSummaryView(long movieId, BigDecimal average, int ratingCount) {
}
