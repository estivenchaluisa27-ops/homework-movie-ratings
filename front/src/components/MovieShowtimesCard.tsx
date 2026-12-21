import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Card from '@mui/material/Card'
import Chip from '@mui/material/Chip'
import Stack from '@mui/material/Stack'
import Typography from '@mui/material/Typography'
import { Link } from 'react-router'
import type { MovieShowtimesView, ScreeningFormat, ScreeningShowtimeView } from '../api/views.ts'
import { formatAverage, formatTime, formatUsd, isInThePast, screeningFormatLabels } from '../formatting/formatters.ts'
import MoviePoster from './MoviePoster.tsx'
import RatingStars from './RatingStars.tsx'

const orderedFormats = Object.keys(screeningFormatLabels) as ScreeningFormat[]

function describeAvailability(screening: ScreeningShowtimeView, hasStarted: boolean): string {
  if (hasStarted) {
    return 'Ya empezó'
  }
  return screening.availableSeats === 0 ? 'Agotada' : `${screening.availableSeats} libres`
}

function ScreeningButton({ screening }: { screening: ScreeningShowtimeView }) {
  const hasStarted = isInThePast(screening.startsAt)

  return (
    <Button
      component={Link}
      to={`/screenings/${screening.screeningId}`}
      variant="outlined"
      disabled={hasStarted || screening.availableSeats === 0}
      sx={{ flexDirection: 'column', minWidth: 112 }}
    >
      <Typography component="span" sx={{ fontWeight: 700 }}>
        {formatTime(screening.startsAt)}
      </Typography>
      <Typography component="span" variant="caption" sx={{ textTransform: 'none' }}>
        {describeAvailability(screening, hasStarted)}
      </Typography>
    </Button>
  )
}

interface MovieShowtimesCardProperties {
  movie: MovieShowtimesView
  onRate: (movie: MovieShowtimesView) => void
}

export default function MovieShowtimesCard({ movie, onRate }: MovieShowtimesCardProperties) {
  return (
    <Card sx={{ display: 'flex', gap: 2, padding: 2 }}>
      <MoviePoster movieId={movie.movieId} title={movie.title} />
      <Stack spacing={1.5} sx={{ minWidth: 0, flexGrow: 1 }}>
        <Box>
          <Typography variant="h6" component="h2">
            {movie.title}
          </Typography>
          <Typography variant="body2" color="textSecondary">
            {movie.durationInMinutes} min
          </Typography>
          <Stack direction="row" useFlexGap spacing={1} sx={{ alignItems: 'center', flexWrap: 'wrap', marginTop: 0.5 }}>
            <Chip size="small" label={movie.ageRating} />
            <RatingStars average={movie.averageRating} ratingCount={movie.ratingCount} />
            <Typography variant="body2" color="textSecondary">
              {movie.ratingCount > 0
                ? `${formatAverage(movie.averageRating)} (${movie.ratingCount})`
                : 'Sin calificaciones'}
            </Typography>
            <Button size="small" variant="outlined" onClick={() => onRate(movie)}>
              Calificar
            </Button>
          </Stack>
        </Box>
        {orderedFormats.map((screeningFormat) => {
          const screenings = movie.screenings.filter((screening) => screening.screeningFormat === screeningFormat)
          return (
            screenings.length > 0 && (
              <Box key={screeningFormat}>
                <Typography variant="subtitle2" color="secondary" sx={{ marginBottom: 0.5 }}>
                  {screeningFormatLabels[screeningFormat]} — {formatUsd(screenings[0].seatPrice)}
                </Typography>
                <Stack direction="row" useFlexGap spacing={1} sx={{ flexWrap: 'wrap' }}>
                  {screenings.map((screening) => (
                    <ScreeningButton key={screening.screeningId} screening={screening} />
                  ))}
                </Stack>
              </Box>
            )
          )
        })}
      </Stack>
    </Card>
  )
}
