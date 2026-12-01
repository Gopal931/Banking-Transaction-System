import { useState, useEffect } from 'react';
import {
  Box,
  Card,
  CardContent,
  Typography,
  TextField,
  Button,
  Alert,
  Divider,
  CircularProgress,
  IconButton,
  Tooltip,
  InputAdornment,
} from '@mui/material';
import { Navigate, useLocation, useNavigate } from 'react-router-dom';
import AccountBalanceIcon from '@mui/icons-material/AccountBalance';
import RefreshIcon from '@mui/icons-material/Refresh';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import ErrorOutlinedIcon from '@mui/icons-material/ErrorOutlined';
import AdminPanelSettingsIcon from '@mui/icons-material/AdminPanelSettings';
import Visibility from '@mui/icons-material/Visibility';
import VisibilityOff from '@mui/icons-material/VisibilityOff';
import { getHealthStatus } from '../../services/api';
import { useAuth } from '../../hooks';

const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function resolveLoginError(error) {
  const status = error?.response?.status;
  const serverMessage = error?.response?.data?.message;

  if (status === 401) {
    return serverMessage || 'Invalid email or password.';
  }
  if (status === 403) {
    return serverMessage || 'Access denied. Please verify your customer account status.';
  }
  if (status === 400) {
    return serverMessage || 'Please enter a valid email address and password.';
  }
  if (!error?.response) {
    return 'Unable to reach the authentication server. Please verify the backend is running.';
  }
  return serverMessage || error?.message || 'Sign in failed. Please try again.';
}

export default function CustomerLoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { authLoading, isAuthenticated, isCustomer, loginCustomer } = useAuth();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [fieldErrors, setFieldErrors] = useState({ email: '', password: '' });
  const [submitError, setSubmitError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const [healthStatus, setHealthStatus] = useState(null);
  const [healthLoading, setHealthLoading] = useState(true);
  const [healthError, setHealthError] = useState(null);

  const testBackendConnection = () => {
    setHealthLoading(true);
    setHealthError(null);
    getHealthStatus()
      .then((data) => {
        setHealthStatus(data);
        setHealthError(null);
      })
      .catch((err) => {
        setHealthError(err.message || 'Unable to reach backend');
        setHealthStatus(null);
      })
      .finally(() => {
        setHealthLoading(false);
      });
  };

  useEffect(() => {
    let isMounted = true;
    getHealthStatus()
      .then((data) => {
        if (isMounted) {
          setHealthStatus(data);
          setHealthError(null);
          setHealthLoading(false);
        }
      })
      .catch((err) => {
        if (isMounted) {
          setHealthError(err.message || 'Unable to reach backend');
          setHealthStatus(null);
          setHealthLoading(false);
        }
      });

    return () => {
      isMounted = false;
    };
  }, []);

  const requestedPath = location.state?.from?.pathname;
  const targetPath =
    requestedPath && requestedPath.startsWith('/customer') && requestedPath !== '/customer/login'
      ? requestedPath
      : '/customer/dashboard';

  if (!authLoading && isAuthenticated && isCustomer) {
    return <Navigate to={targetPath} replace />;
  }

  const routeAccessDenied = location.state?.accessDenied || '';
  const displayedError = submitError || routeAccessDenied;

  const validateForm = () => {
    const trimmedEmail = email.trim();
    const nextErrors = { email: '', password: '' };

    if (!trimmedEmail) {
      nextErrors.email = 'Email address is required.';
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
      await loginCustomer(email.trim(), password);
      navigate(targetPath, { replace: true });
    } catch (error) {
      setSubmitError(resolveLoginError(error));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Box
      sx={{
        minHeight: '100vh',
        bgcolor: 'background.default',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        p: 2,
      }}
    >
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5, mb: 3 }}>
        <AccountBalanceIcon sx={{ fontSize: 36, color: 'primary.main' }} />
        <Typography variant="h5" sx={{ fontWeight: 700, color: 'primary.main' }}>
          NewGen Banking
        </Typography>
      </Box>

      <Card sx={{ maxWidth: 460, width: '100%', p: { xs: 2, sm: 3 } }}>
        <CardContent>
          <Box sx={{ textAlign: 'center', mb: 3 }}>
            <Typography variant="h5" sx={{ fontWeight: 700, color: 'text.primary' }}>
              Customer Login
            </Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
              Sign in to manage your bank accounts & transactions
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
              id="customer-email"
              name="email"
              label="Email Address"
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
              id="customer-password"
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

          <Divider sx={{ my: 2.5 }}>
            <Typography variant="caption" color="text.secondary">
              SYSTEM STATUS
            </Typography>
          </Divider>

          <Box
            sx={{
              p: 2,
              borderRadius: 2,
              bgcolor: 'background.default',
              border: '1px solid rgba(0, 0, 0, 0.08)',
            }}
          >
            <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', mb: 1 }}>
              <Typography variant="caption" sx={{ fontWeight: 700, letterSpacing: 0.5 }}>
                BACKEND CONNECTION
              </Typography>
              <Tooltip title="Retest backend health endpoint">
                <span>
                  <IconButton size="small" onClick={testBackendConnection} disabled={healthLoading}>
                    <RefreshIcon fontSize="small" />
                  </IconButton>
                </span>
              </Tooltip>
            </Box>

            {healthLoading && (
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                <CircularProgress size={16} />
                <Typography variant="body2" color="text.secondary">
                  Testing GET /api/health...
                </Typography>
              </Box>
            )}

            {!healthLoading && healthStatus && (
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, color: 'success.main' }}>
                <CheckCircleIcon fontSize="small" />
                <Typography variant="body2" sx={{ fontWeight: 600 }}>
                  Connected: {healthStatus.status} - {healthStatus.message}
                </Typography>
              </Box>
            )}

            {!healthLoading && healthError && (
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, color: 'error.main' }}>
                <ErrorOutlinedIcon fontSize="small" />
                <Typography variant="caption" sx={{ fontWeight: 500 }}>
                  Backend Offline ({healthError}). Ensure backend is started on port 8080.
                </Typography>
              </Box>
            )}
          </Box>

          <Box sx={{ mt: 3, textAlign: 'center' }}>
            <Button
              variant="text"
              size="small"
              startIcon={<AdminPanelSettingsIcon />}
              onClick={() => navigate('/admin/login')}
              disabled={submitting}
            >
              Go to Admin Login
            </Button>
          </Box>
        </CardContent>
      </Card>
    </Box>
  );
}
