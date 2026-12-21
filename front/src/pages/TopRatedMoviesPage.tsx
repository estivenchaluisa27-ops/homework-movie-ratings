import Alert from '@mui/material/Alert'
import Button from '@mui/material/Button'
import Card from '@mui/material/Card'
import Stack from '@mui/material/Stack'
import Table from '@mui/material/Table'
import TableBody from '@mui/material/TableBody'
import TableCell from '@mui/material/TableCell'
import TableHead from '@mui/material/TableHead'
import TableRow from '@mui/material/TableRow'
import Typography from '@mui/material/Typography'
import { fetchTopRatedMovies } from '../api/cinemaApi.ts'
import { useRemoteView } from '../api/useRemoteView.ts'
import type { TopRatedMovieView } from '../api/views.ts'
import LoadingIndicator from '../components/LoadingIndicator.tsx'
import RatingStars from '../components/RatingStars.tsx'
import { formatAverage } from '../formatting/formatters.ts'

function TopRatedMoviesTable({ movies }: { movies: TopRatedMovieView[] }) {
  return (
    <Card>
      <Table>
        <TableHead>
          <TableRow>
            <TableCell align="right">Puesto</TableCell>
            <TableCell>Película</TableCell>
            <TableCell>Promedio</TableCell>
            <TableCell align="right">Calificaciones</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {movies.map((movie) => (
            <TableRow key={movie.movieId}>
              <TableCell align="right">#{movie.position}</TableCell>
              <TableCell>{movie.title}</TableCell>
              <TableCell>
                <Stack direction="row" spacing={1} sx={{ alignItems: 'center' }}>
                  <RatingStars average={movie.average} ratingCount={movie.ratingCount} />
                  <Typography variant="body2">{formatAverage(movie.average)}</Typography>
                </Stack>
              </TableCell>
              <TableCell align="right">{movie.ratingCount}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </Card>
  )
}

export default function TopRatedMoviesPage() {
  const { view: movies, errorMessage, refresh } = useRemoteView(fetchTopRatedMovies)

  return (
    <Stack spacing={3}>
      <Stack direction="row" useFlexGap spacing={2} sx={{ alignItems: 'center', flexWrap: 'wrap' }}>
        <Typography variant="h4" component="h1" sx={{ flexGrow: 1 }}>
          Mejor calificadas
        </Typography>
        <Button variant="outlined" onClick={() => refresh()}>
          Actualizar
        </Button>
      </Stack>
      {errorMessage && <Alert severity="error">{errorMessage}</Alert>}
      {!movies && !errorMessage && <LoadingIndicator />}
      {movies?.length === 0 && <Alert severity="info">Todavía no hay calificaciones.</Alert>}
      {movies && movies.length > 0 && <TopRatedMoviesTable movies={movies} />}
    </Stack>
  )
}
