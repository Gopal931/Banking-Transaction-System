import { useState } from 'react';
import {
  Box,
  Card,
  CardContent,
  Typography,
  TextField,
  Button,
  Alert,
  Divider,
  InputAdornment,
  IconButton,
  CircularProgress,
} from '@mui/material';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import SecurityIcon from '@mui/icons-material/Security';
import PersonIcon from '@mui/icons-material/Person';
import Visibility from '@mui/icons-material/Visibility';
import VisibilityOff from '@mui/icons-material/VisibilityOff';
import { useAuth } from '../../hooks';

const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function resolveErrorMessage(error) {
  const status = error?.response?.status;
  const serverMessage = error?.response?.data?.message;

  if (status === 401) {
    return serverMessage || 'Invalid email or password.';
  }
  if (status === 403) {
    return serverMessage || 'You do not have administrator permissions to sign in here.';
  }
  if (status === 400) {
    return serverMessage || 'Please enter a valid email address and password.';
  }
  if (!error?.response) {
    return 'Unable to reach the authentication server. Please verify the backend is running.';
  }
  return serverMessage || error?.message || 'Authentication failed. Please try again.';
}

export default function AdminLoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { authLoading, isAuthenticated, isAdmin, loginAdmin } = useAuth();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [fieldErrors, setFieldErrors] = useState({ email: '', password: '' });
  const [submitError, setSubmitError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const requestedPath = location.state?.from?.pathname;
  const targetPath =
    requestedPath && requestedPath.startsWith('/admin') && requestedPath !== '/admin/login'
      ? requestedPath
      : '/admin/dashboard';

  if (!authLoading && isAuthenticated && isAdmin) {
    return <Navigate to={targetPath} replace />;
  }

  const routeAccessDenied = location.state?.accessDenied || '';
  const displayedError = submitError || routeAccessDenied;

  const validateForm = () => {
    const trimmedEmail = email.trim();
    const nextErrors = { email: '', password: '' };

    if (!trimmedEmail) {
      nextErrors.email = 'Admin email is required.';
    } else if (!EMAIL_REGEX.test(trimmedEmail)) {
      nextErrors.email = 'Enter a valid email address.';
    }

    if (!password) {
      nextErrors.password = 'Password is required.';
    }

    setFieldErrors(nextErrors);
    return !nextErrors.email && !nextErrors.password;
  };

  const handleLoginSubmit = async (e) => {
    e.preventDefault();
    if (submitting || authLoading) {
      return;
    }

    setSubmitError('');
    if (!validateForm()) {
      return;
    }

    setSubmitting(true);
    try {
      await loginAdmin(email.trim(), password);
      navigate(targetPath, { replace: true });
    } catch (error) {
      setSubmitError(resolveErrorMessage(error));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Box
      sx={{
        minHeight: '100vh',
        bgcolor: '#0f172a',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        p: 2,
      }}
    >
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, mb: 3 }}>
        <SecurityIcon sx={{ fontSize: 36, color: '#38bdf8' }} />
        <Typography variant="h5" sx={{ fontWeight: 700, color: '#ffffff' }}>
          NewGen Banking
        </Typography>
      </Box>

      <Card sx={{ maxWidth: 460, width: '100%', p: { xs: 2, sm: 3 }, bgcolor: '#ffffff' }}>
        <CardContent>
          <Box sx={{ textAlign: 'center', mb: 3 }}>
            <Typography variant="h5" sx={{ fontWeight: 700, color: '#0f172a' }}>
              Admin Login
            </Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
              System Administration & Core Operations Console
            </Typography>
          </Box>

          {displayedError && (
            <Alert severity="error" sx={{ mb: 2.5 }} role="alert">
              {displayedError}
            </Alert>
          )}

          <Box component="form" onSubmit={handleLoginSubmit} noValidate>
            <TextField
              fullWidth
              id="admin-email"
              name="email"
              label="Admin Email"
              type="email"
              autoComplete="email"
              value={email}
              onChange={(e) => {
                setEmail(e.target.value);
                if (fieldErrors.email) {
                  setFieldErrors((prev) => ({ ...prev, email: '' }));
                }
              }}
              error={Boolean(fieldErrors.email)}
              helperText={fieldErrors.email}
              disabled={submitting}
              margin="normal"
              required
              size="small"
            />
            <TextField
              fullWidth
              id="admin-password"
              name="password"
              label="Password"
              type={showPassword ? 'text' : 'password'}
              autoComplete="current-password"
              value={password}
              onChange={(e) => {
                setPassword(e.target.value);
                if (fieldErrors.password) {
                  setFieldErrors((prev) => ({ ...prev, password: '' }));
                }
              }}
              error={Boolean(fieldErrors.password)}
              helperText={fieldErrors.password}
              disabled={submitting}
              margin="normal"
              required
              size="small"
              slotProps={{
                input: {
                  endAdornment: (
                    <InputAdornment position="end">
                      <IconButton
                        aria-label={showPassword ? 'Hide password' : 'Show password'}
                        onClick={() => setShowPassword((prev) => !prev)}
                        onMouseDown={(e) => e.preventDefault()}
                        edge="end"
                        size="small"
                        disabled={submitting}
                      >
                        {showPassword ? <VisibilityOff fontSize="small" /> : <Visibility fontSize="small" />}
                      </IconButton>
                    </InputAdornment>
                  ),
                },
              }}
            />

            <Button
              type="submit"
              fullWidth
              variant="contained"
              color="secondary"
              size="large"
              disabled={submitting || authLoading}
              sx={{ mt: 3, mb: 2, py: 1.2 }}
            >
              {submitting ? (
                <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                  <CircularProgress size={20} color="inherit" />
                  <span>Signing In...</span>
                </Box>
              ) : (
                'Sign In'
              )}
            </Button>
          </Box>

          <Divider sx={{ my: 2 }} />

          <Box sx={{ textAlign: 'center' }}>
            <Button
              variant="text"
              size="small"
              startIcon={<PersonIcon />}
              onClick={() => navigate('/customer/login')}
              disabled={submitting}
            >
              Return to Customer Login
            </Button>
          </Box>
        </CardContent>
      </Card>
    </Box>
  );
}
