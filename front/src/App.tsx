import Container from '@mui/material/Container'
import { Navigate, Route, Routes } from 'react-router'
import NavigationBar from './components/NavigationBar.tsx'
import ActiveCustomerProvider from './customers/ActiveCustomerProvider.tsx'
import CustomerTicketsPage from './pages/CustomerTicketsPage.tsx'
import SeatSelectionPage from './pages/SeatSelectionPage.tsx'
import ShowtimesPage from './pages/ShowtimesPage.tsx'
import SynchronizationLabPage from './pages/SynchronizationLabPage.tsx'
import TopRatedMoviesPage from './pages/TopRatedMoviesPage.tsx'

export default function App() {
  return (
    <ActiveCustomerProvider>
      <NavigationBar />
      <Container sx={{ paddingY: 4 }}>
        <Routes>
          <Route path="/" element={<ShowtimesPage />} />
          <Route path="/screenings/:screeningId" element={<SeatSelectionPage />} />
          <Route path="/customer-tickets" element={<CustomerTicketsPage />} />
          <Route path="/top-rated-movies" element={<TopRatedMoviesPage />} />
          <Route path="/synchronization-lab" element={<SynchronizationLabPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </Container>
    </ActiveCustomerProvider>
  )
}
