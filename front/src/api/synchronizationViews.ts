export type SynchronizationMode = 'IMMEDIATE' | 'EVENTUAL'

export interface SynchronizationStatusView {
  mode: SynchronizationMode
  artificialDelayMilliseconds: number
  boxOfficeReportCron: string
  movieRatingRankingCron: string
}

export interface ReadModelRebuildSummary {
  keyCount: number
  totalMilliseconds: number
}

export interface ScreeningConsistencyView {
  screeningId: number
  consistent: boolean
  postgresTakenSeats: string[]
  redisTakenSeats: string[]
  missingInRedis: string[]
  unexpectedInRedis: string[]
}

export interface ScreeningOccupancyView {
  screeningId: number
  movieTitle: string
  auditoriumName: string
  startsAt: string
  soldSeats: number
  totalSeats: number
}

export interface CinemaComplexBoxOfficeView {
  cinemaComplexId: number
  cinemaComplexName: string
  soldTickets: number
  revenue: number
  generatedAt: string
  screenings: ScreeningOccupancyView[]
}
