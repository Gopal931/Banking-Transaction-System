import { Box, CircularProgress, Typography } from '@mui/material';
import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../hooks';

export default function ProtectedAdminRoute() {
  const { authLoading, isAuthenticated, isAdmin } = useAuth();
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
        <CircularProgress color="secondary" />
        <Typography variant="body2" color="text.secondary">
          Verifying administrator session...
        </Typography>
      </Box>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/admin/login" replace state={{ from: location }} />;
  }

  if (!isAdmin) {
    return (
      <Navigate
        to="/admin/login"
        replace
        state={{
          accessDenied: 'Administrator privileges are required to access the Admin Console.',
        }}
      />
    );
  }

  return <Outlet />;
}
