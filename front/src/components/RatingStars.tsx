import StarIcon from '@mui/icons-material/Star'
import StarBorderIcon from '@mui/icons-material/StarBorder'
import StarHalfIcon from '@mui/icons-material/StarHalf'
import Box from '@mui/material/Box'
import Stack from '@mui/material/Stack'
import { formatAverage } from '../formatting/formatters.ts'

const starPositions = [1, 2, 3, 4, 5]

function StarForPosition({ average, position }: { average: number; position: number }) {
  if (average >= position - 0.25) {
    return <StarIcon fontSize="small" color="primary" />
  }
  if (average >= position - 0.75) {
    return <StarHalfIcon fontSize="small" color="primary" />
  }
  return <StarBorderIcon fontSize="small" color="disabled" />
}

export default function RatingStars({ average, ratingCount }: { average: number; ratingCount: number }) {
  return (
    <Stack
      direction="row"
      spacing={0.25}
      role="img"
      aria-label={`Promedio ${formatAverage(average)} de 5 con ${ratingCount} calificaciones`}
    >
      {starPositions.map((position) => (
        <Box key={position} component="span" sx={{ display: 'inline-flex' }}>
          <StarForPosition average={average} position={position} />
        </Box>
      ))}
    </Stack>
  )
}
