import { Box, CircularProgress, Typography } from '@mui/material';
import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../hooks';

export default function ProtectedCustomerRoute() {
  const { authLoading, isAuthenticated, isCustomer } = useAuth();
  const location = useLocation();

  if (authLoading) {
    return (
      <Box
        sx={{
          minHeight: '100vh',
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          gap: 2,
          bgcolor: 'background.default',
        }}
      >
        <CircularProgress color="primary" />
        <Typography variant="body2" color="text.secondary">
          Verifying customer session...
        </Typography>
      </Box>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/customer/login" replace state={{ from: location }} />;
  }

  if (!isCustomer) {
    return (
      <Navigate
        to="/customer/login"
        replace
        state={{
          accessDenied: 'Customer account credentials are required to access the Customer Portal.',
        }}
      />
    );
  }

  return <Outlet />;
}
