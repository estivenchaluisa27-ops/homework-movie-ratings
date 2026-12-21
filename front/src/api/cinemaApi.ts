import { deleteResource, getJson, postJson } from './httpClient.ts'
import type {
  CinemaComplexView,
  CustomerTicketView,
  MovieRatingSummaryView,
  SeatMapView,
  ShowtimesView,
  TopRatedMovieView,
} from './views.ts'

export function fetchCinemaComplexes(): Promise<CinemaComplexView[]> {
  return getJson('/api/cinema-complexes')
}

export function fetchShowtimes(cinemaComplexId: number, date: string): Promise<ShowtimesView> {
  return getJson(`/api/cinema-complexes/${cinemaComplexId}/showtimes?date=${date}`)
}

export function fetchSeatMap(screeningId: number): Promise<SeatMapView> {
  return getJson(`/api/screenings/${screeningId}/seat-map`)
}

export function fetchCustomerTickets(customerId: number): Promise<CustomerTicketView[]> {
  return getJson(`/api/customers/${customerId}/tickets`)
}

export function purchaseTickets(
  screeningId: number,
  customerId: number,
  seatCodes: string[],
): Promise<{ ticketPurchaseId: string }> {
  return postJson('/api/ticket-purchases', { screeningId, customerId, seatCodes })
}

export function cancelTicketPurchase(ticketPurchaseId: string): Promise<void> {
  return deleteResource(`/api/ticket-purchases/${ticketPurchaseId}`)
}

export function rateMovie(movieId: number, customerId: number, stars: number): Promise<{ movieRatingId: string }> {
  return postJson('/api/movie-ratings', { movieId, customerId, stars })
}

export function fetchMovieRatingSummary(movieId: number): Promise<MovieRatingSummaryView> {
  return getJson(`/api/movies/${movieId}/rating`)
}

export function fetchTopRatedMovies(): Promise<TopRatedMovieView[]> {
  return getJson('/api/top-rated-movies')
}
