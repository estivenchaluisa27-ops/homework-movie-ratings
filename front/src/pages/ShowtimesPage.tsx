import Alert from '@mui/material/Alert'
import FormControl from '@mui/material/FormControl'
import InputLabel from '@mui/material/InputLabel'
import MenuItem from '@mui/material/MenuItem'
import Select from '@mui/material/Select'
import Snackbar from '@mui/material/Snackbar'
import Stack from '@mui/material/Stack'
import Tab from '@mui/material/Tab'
import Tabs from '@mui/material/Tabs'
import Typography from '@mui/material/Typography'
import { useCallback, useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { fetchCinemaComplexes, fetchShowtimes } from '../api/cinemaApi.ts'
import { useRemoteView } from '../api/useRemoteView.ts'
import type { CinemaComplexView, MovieShowtimesView } from '../api/views.ts'
import LoadingIndicator from '../components/LoadingIndicator.tsx'
import MovieRatingDialog from '../components/MovieRatingDialog.tsx'
import MovieShowtimesCard from '../components/MovieShowtimesCard.tsx'
import { useActiveCustomer } from '../customers/activeCustomerContext.ts'
import { listSelectableDates } from '../formatting/formatters.ts'

const selectableDayCount = 4
const ratingPollingIntervalInMilliseconds = 1000
const ratingPollingTimeoutInMilliseconds = 15000

function Showtimes({ cinemaComplexId, date }: { cinemaComplexId: number; date: string }) {
  const { customerId } = useActiveCustomer()
  const loadShowtimes = useCallback(() => fetchShowtimes(cinemaComplexId, date), [cinemaComplexId, date])
  const { view: showtimes, errorMessage, refresh } = useRemoteView(loadShowtimes)
  const [movieToRate, setMovieToRate] = useState<MovieShowtimesView | null>(null)
  const [notification, setNotification] = useState<string | null>(null)
  const [isWaitingForRating, setIsWaitingForRating] = useState(false)

  useEffect(() => {
    if (!isWaitingForRating) {
      return
    }
    const pollingInterval = setInterval(refresh, ratingPollingIntervalInMilliseconds)
    const pollingTimeout = setTimeout(() => setIsWaitingForRating(false), ratingPollingTimeoutInMilliseconds)
    return () => {
      clearInterval(pollingInterval)
      clearTimeout(pollingTimeout)
    }
  }, [isWaitingForRating, refresh])

  function handleRated() {
    setNotification('Calificación enviada.')
    setIsWaitingForRating(true)
    refresh()
  }

  if (errorMessage) {
    return <Alert severity="error">{errorMessage}</Alert>
  }
  if (!showtimes) {
    return <LoadingIndicator />
  }
  if (showtimes.movies.length === 0) {
    return <Alert severity="info">No hay funciones para esta fecha.</Alert>
  }
  return (
    <Stack spacing={2}>
      {showtimes.movies.map((movie) => (
        <MovieShowtimesCard key={movie.movieId} movie={movie} onRate={setMovieToRate} />
      ))}
      {movieToRate && (
        <MovieRatingDialog
          movie={movieToRate}
          customerId={customerId}
          onClose={() => setMovieToRate(null)}
          onRated={handleRated}
        />
      )}
      <Snackbar
        open={notification !== null}
        autoHideDuration={5000}
        onClose={() => setNotification(null)}
        message={notification}
      />
    </Stack>
  )
}

function ShowtimesSelection({ cinemaComplexes }: { cinemaComplexes: CinemaComplexView[] }) {
  const [searchParameters, setSearchParameters] = useSearchParams()
  const [selectableDates] = useState(() => listSelectableDates(selectableDayCount))

  const cities = [...new Set(cinemaComplexes.map((cinemaComplex) => cinemaComplex.city))]
  const requestedComplexId = Number(searchParameters.get('cinemaComplexId'))
  const selectedComplex =
    cinemaComplexes.find((cinemaComplex) => cinemaComplex.cinemaComplexId === requestedComplexId) ??
    cinemaComplexes[0]
  const complexesOfSelectedCity = cinemaComplexes.filter(
    (cinemaComplex) => cinemaComplex.city === selectedComplex.city,
  )
  const selectedDate =
    selectableDates.find((selectableDate) => selectableDate.isoDate === searchParameters.get('date')) ??
    selectableDates[0]

  function updateSelection(cinemaComplexId: number, date: string) {
    setSearchParameters({ cinemaComplexId: String(cinemaComplexId), date }, { replace: true })
  }

  function selectCity(city: string) {
    const firstComplexOfCity =
      cinemaComplexes.find((cinemaComplex) => cinemaComplex.city === city) ?? selectedComplex
    updateSelection(firstComplexOfCity.cinemaComplexId, selectedDate.isoDate)
  }

  return (
    <Stack spacing={3}>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
        <FormControl sx={{ minWidth: 180 }}>
          <InputLabel id="city-label">Ciudad</InputLabel>
          <Select
            labelId="city-label"
            label="Ciudad"
            value={selectedComplex.city}
            onChange={(event) => selectCity(event.target.value)}
          >
            {cities.map((city) => (
              <MenuItem key={city} value={city}>
                {city}
              </MenuItem>
            ))}
          </Select>
        </FormControl>
        <FormControl sx={{ minWidth: 280 }}>
          <InputLabel id="cinema-complex-label">Complejo</InputLabel>
          <Select
            labelId="cinema-complex-label"
            label="Complejo"
            value={selectedComplex.cinemaComplexId}
            onChange={(event) => updateSelection(Number(event.target.value), selectedDate.isoDate)}
          >
            {complexesOfSelectedCity.map((cinemaComplex) => (
              <MenuItem key={cinemaComplex.cinemaComplexId} value={cinemaComplex.cinemaComplexId}>
                {cinemaComplex.name}
              </MenuItem>
            ))}
          </Select>
        </FormControl>
      </Stack>
      <Tabs
        value={selectedDate.isoDate}
        onChange={(_, date: string) => updateSelection(selectedComplex.cinemaComplexId, date)}
        variant="scrollable"
        aria-label="Fecha"
      >
        {selectableDates.map((selectableDate) => (
          <Tab key={selectableDate.isoDate} value={selectableDate.isoDate} label={selectableDate.label} />
        ))}
      </Tabs>
      <Showtimes cinemaComplexId={selectedComplex.cinemaComplexId} date={selectedDate.isoDate} />
    </Stack>
  )
}

export default function ShowtimesPage() {
  const { view: cinemaComplexes, errorMessage } = useRemoteView(fetchCinemaComplexes)

  return (
    <Stack spacing={3}>
      <Typography variant="h4" component="h1">
        Cartelera
      </Typography>
      {errorMessage && <Alert severity="error">{errorMessage}</Alert>}
      {!errorMessage && !cinemaComplexes && <LoadingIndicator />}
      {cinemaComplexes && cinemaComplexes.length > 0 && <ShowtimesSelection cinemaComplexes={cinemaComplexes} />}
    </Stack>
  )
}
