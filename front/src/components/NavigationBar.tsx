import TheatersIcon from '@mui/icons-material/Theaters'
import AppBar from '@mui/material/AppBar'
import Button from '@mui/material/Button'
import MenuItem from '@mui/material/MenuItem'
import Select from '@mui/material/Select'
import Toolbar from '@mui/material/Toolbar'
import Typography from '@mui/material/Typography'
import { Link } from 'react-router'
import { useActiveCustomer } from '../customers/activeCustomerContext.ts'
import { customers } from '../customers/customers.ts'
import SynchronizationModeChip from './SynchronizationModeChip.tsx'

export default function NavigationBar() {
  const { customerId, selectCustomer } = useActiveCustomer()

  return (
    <AppBar position="sticky" color="default">
      <Toolbar sx={{ gap: 1, flexWrap: 'wrap', paddingY: 1 }}>
        <TheatersIcon color="primary" />
        <Typography variant="h6" component="span" sx={{ flexGrow: 1, fontWeight: 700 }}>
          CineCentral
        </Typography>
        <Button component={Link} to="/" color="inherit">
          Cartelera
        </Button>
        <Button component={Link} to="/customer-tickets" color="inherit">
          Mis entradas
        </Button>
        <Button component={Link} to="/top-rated-movies" color="inherit">
          Mejor calificadas
        </Button>
        <Button component={Link} to="/synchronization-lab" color="inherit">
          Laboratorio
        </Button>
        <SynchronizationModeChip />
        <Select
          size="small"
          value={customerId}
          onChange={(event) => selectCustomer(Number(event.target.value))}
          aria-label="Cliente activo"
        >
          {customers.map((customer) => (
            <MenuItem key={customer.customerId} value={customer.customerId}>
              {customer.fullName}
            </MenuItem>
          ))}
        </Select>
      </Toolbar>
    </AppBar>
  )
}
