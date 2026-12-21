import StarIcon from '@mui/icons-material/Star'
import StarBorderIcon from '@mui/icons-material/StarBorder'
import Alert from '@mui/material/Alert'
import Button from '@mui/material/Button'
import Dialog from '@mui/material/Dialog'
import DialogActions from '@mui/material/DialogActions'
import DialogContent from '@mui/material/DialogContent'
import DialogTitle from '@mui/material/DialogTitle'
import IconButton from '@mui/material/IconButton'
import Stack from '@mui/material/Stack'
import Typography from '@mui/material/Typography'
import { useState } from 'react'
import { rateMovie } from '../api/cinemaApi.ts'
import type { MovieShowtimesView } from '../api/views.ts'

const starOptions = [1, 2, 3, 4, 5]

interface MovieRatingDialogProperties {
  movie: MovieShowtimesView
  customerId: number
  onClose: () => void
  onRated: () => void
}

export default function MovieRatingDialog({ movie, customerId, onClose, onRated }: MovieRatingDialogProperties) {
  const [stars, setStars] = useState(0)
  const [errorMessage, setErrorMessage] = useState<string | null>(null)
  const [isSaving, setIsSaving] = useState(false)

  async function submitRating() {
    setIsSaving(true)
    setErrorMessage(null)
    try {
      await rateMovie(movie.movieId, customerId, stars)
      onRated()
      onClose()
    } catch (error) {
      setErrorMessage((error as Error).message)
      setIsSaving(false)
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Calificar {movie.title}</DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          <Typography color="textSecondary">¿Cuántas estrellas le das a esta película?</Typography>
          <Stack direction="row" spacing={1} sx={{ justifyContent: 'center' }}>
            {starOptions.map((starOption) => (
              <IconButton
                key={starOption}
                aria-label={`${starOption} ${starOption === 1 ? 'estrella' : 'estrellas'}`}
                aria-pressed={stars >= starOption}
                color={stars >= starOption ? 'primary' : 'default'}
                onClick={() => setStars(starOption)}
              >
                {stars >= starOption ? <StarIcon fontSize="large" /> : <StarBorderIcon fontSize="large" />}
              </IconButton>
            ))}
          </Stack>
          {errorMessage && <Alert severity="error">{errorMessage}</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancelar</Button>
        <Button variant="contained" disabled={stars === 0} loading={isSaving} onClick={submitRating}>
          Enviar calificación
        </Button>
      </DialogActions>
    </Dialog>
  )
}
