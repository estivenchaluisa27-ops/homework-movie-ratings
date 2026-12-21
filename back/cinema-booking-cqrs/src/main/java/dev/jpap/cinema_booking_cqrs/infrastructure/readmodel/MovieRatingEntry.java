package dev.jpap.cinema_booking_cqrs.infrastructure.readmodel;

import java.time.Instant;

public record MovieRatingEntry(int stars, Instant ratedAt) {
}
