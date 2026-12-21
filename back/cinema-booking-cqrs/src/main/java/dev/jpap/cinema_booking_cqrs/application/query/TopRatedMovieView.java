package dev.jpap.cinema_booking_cqrs.application.query;

import java.math.BigDecimal;

public record TopRatedMovieView(int position, long movieId, String title, BigDecimal average, int ratingCount) {
}
