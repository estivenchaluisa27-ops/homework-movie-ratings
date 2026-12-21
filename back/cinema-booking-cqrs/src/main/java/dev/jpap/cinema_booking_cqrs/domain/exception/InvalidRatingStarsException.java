package dev.jpap.cinema_booking_cqrs.domain.exception;

public class InvalidRatingStarsException extends BusinessRuleViolationException {

	public InvalidRatingStarsException(int stars) {
		super("Rating stars must be between 1 and 5: " + stars);
	}

}
