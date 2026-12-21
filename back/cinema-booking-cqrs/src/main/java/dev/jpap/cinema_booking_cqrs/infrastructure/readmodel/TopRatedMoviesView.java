package dev.jpap.cinema_booking_cqrs.infrastructure.readmodel;

import dev.jpap.cinema_booking_cqrs.application.query.TopRatedMovieView;

import java.time.Instant;
import java.util.List;

public record TopRatedMoviesView(Instant generatedAt, List<TopRatedMovieView> movies) {
}
