import { useEffect, useState } from 'react';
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
  InputAdornment,
  IconButton,
  List,
  ListItem,
  ListItemIcon,
  ListItemText,
} from '@mui/material';
import { useNavigate, useSearchParams } from 'react-router-dom';
import AccountBalanceIcon from '@mui/icons-material/AccountBalance';
import Visibility from '@mui/icons-material/Visibility';
import VisibilityOff from '@mui/icons-material/VisibilityOff';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import RadioButtonUncheckedIcon from '@mui/icons-material/RadioButtonUnchecked';
import LoginIcon from '@mui/icons-material/Login';
import {
  validateActivationToken,
  activateCustomerAccount,
} from '../../services/api';

const PASSWORD_RULES = [
  {
    id: 'length',
    label: '8 to 100 characters',
    test: (pw) => pw.length >= 8 && pw.length <= 100,
  },
  {
    id: 'upper',
    label: 'At least one uppercase letter (A-Z)',
    test: (pw) => /[A-Z]/.test(pw),
  },
  {
    id: 'lower',
    label: 'At least one lowercase letter (a-z)',
    test: (pw) => /[a-z]/.test(pw),
  },
  {
    id: 'digit',
    label: 'At least one number (0-9)',
    test: (pw) => /\d/.test(pw),
  },
  {
    id: 'special',
    label: 'At least one special character (e.g. !@#$%)',
    test: (pw) => /[^A-Za-z0-9]/.test(pw),
  },
];

function formatDateTime(value) {
  if (!value) return '';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '' : date.toLocaleString();
}

export default function CustomerActivatePage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const token = (searchParams.get('token') || '').trim();

  const [validating, setValidating] = useState(() => Boolean(token));
  const [tokenValid, setTokenValid] = useState(false);
  const [validationData, setValidationData] = useState(null);
  const [validationError, setValidationError] = useState(() =>
    token ? '' : 'Activation token is missing from the link.'
  );

  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirmPassword, setShowConfirmPassword] = useState(false);
  const [fieldErrors, setFieldErrors] = useState({ password: '', confirmPassword: '' });
  const [submitError, setSubmitError] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [activated, setActivated] = useState(false);

  useEffect(() => {
    if (!token) {
      return undefined;
    }

    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setValidating(true);
          setValidationError('');
        }
        return validateActivationToken(token);
      })
      .then((data) => {
        if (!isMounted) return;
        if (data?.valid) {
          setTokenValid(true);
          setValidationData(data);
        } else {
          setTokenValid(false);
          setValidationError(
            'This activation link is invalid, expired, revoked, or has already been used.'
          );
        }
      })
      .catch((err) => {
        if (!isMounted) return;
        setTokenValid(false);
        setValidationError(
          err?.response?.data?.message ||
            'Unable to validate the activation link. Please check your connection or request a new invitation.'
        );
      })
      .finally(() => {
        if (isMounted) {
          setValidating(false);
        }
      });

    return () => {
      isMounted = false;
    };
  }, [token]);

  const validateForm = () => {
    const nextErrors = { password: '', confirmPassword: '' };
    const allRulesMet = PASSWORD_RULES.every((rule) => rule.test(password));

    if (!password) {
      nextErrors.password = 'Password is required.';
    } else if (!allRulesMet) {
      nextErrors.password =
        'Password must be 8-100 characters and include uppercase, lowercase, digit, and special character.';
    }

    if (!confirmPassword) {
      nextErrors.confirmPassword = 'Please confirm your password.';
    } else if (password !== confirmPassword) {
      nextErrors.confirmPassword = 'Passwords do not match.';
    }

    setFieldErrors(nextErrors);
    return !nextErrors.password && !nextErrors.confirmPassword;
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (submitting || !tokenValid || activated) return;

    setSubmitError('');
    if (!validateForm()) {
      return;
    }

    setSubmitting(true);
    try {
      await activateCustomerAccount({ token, password });
      setActivated(true);
      setPassword('');
      setConfirmPassword('');
    } catch (err) {
      const serverData = err?.response?.data;
      if (serverData?.fieldErrors?.password) {
        setFieldErrors((prev) => ({ ...prev, password: serverData.fieldErrors.password }));
      }
      setSubmitError(
        serverData?.message ||
          err?.message ||
          'Unable to activate your account. Please request a new activation link.'
      );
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

      <Card sx={{ maxWidth: 500, width: '100%', p: { xs: 2, sm: 3 } }}>
        <CardContent>
          <Box sx={{ textAlign: 'center', mb: 3 }}>
            <Typography variant="h5" sx={{ fontWeight: 700, color: 'text.primary' }}>
              Activate Online Banking
            </Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
              Set your password to complete account activation
            </Typography>
          </Box>

          {validating && (
            <Box sx={{ display: 'flex', flexDirection: 'column', alignItems: 'center', py: 4, gap: 2 }}>
              <CircularProgress color="primary" />
              <Typography variant="body2" color="text.secondary">
                Validating activation link...
              </Typography>
            </Box>
          )}

          {!validating && !tokenValid && !activated && (
            <Box>
              <Alert severity="error" sx={{ mb: 3 }} role="alert">
                {validationError}
              </Alert>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 3 }}>
                If your invitation has expired or been superseded, please contact a NewGen Banking administrator to send a new activation email.
              </Typography>
              <Button
                fullWidth
                variant="contained"
                startIcon={<LoginIcon />}
                onClick={() => navigate('/customer/login')}
              >
                Go to Customer Login
              </Button>
            </Box>
          )}

          {!validating && activated && (
            <Box>
              <Alert severity="success" sx={{ mb: 3 }} role="status">
                Your online banking account has been activated successfully. You can now sign in with your email and new password.
              </Alert>
              <Button
                fullWidth
                variant="contained"
                size="large"
                startIcon={<LoginIcon />}
                onClick={() => navigate('/customer/login', { replace: true })}
              >
                Proceed to Customer Login
              </Button>
            </Box>
          )}

          {!validating && tokenValid && !activated && (
            <Box component="form" onSubmit={handleSubmit} noValidate>
              {validationData?.email && (
                <Alert severity="info" sx={{ mb: 2.5 }}>
                  Activating account for <strong>{validationData.email}</strong>
                  {validationData.expiresAt
                    ? ` (link expires ${formatDateTime(validationData.expiresAt)})`
                    : ''}
                </Alert>
              )}

              {submitError && (
                <Alert severity="error" sx={{ mb: 2.5 }} role="alert">
                  {submitError}
                </Alert>
              )}

              <TextField
                fullWidth
                id="activate-password"
                name="password"
                label="New Password"
                type={showPassword ? 'text' : 'password'}
                autoComplete="new-password"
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

              <TextField
                fullWidth
                id="activate-confirm-password"
                name="confirmPassword"
                label="Confirm Password"
                type={showConfirmPassword ? 'text' : 'password'}
                autoComplete="new-password"
                value={confirmPassword}
                onChange={(e) => {
                  setConfirmPassword(e.target.value);
                  if (fieldErrors.confirmPassword) {
                    setFieldErrors((prev) => ({ ...prev, confirmPassword: '' }));
                  }
                }}
                error={Boolean(fieldErrors.confirmPassword)}
                helperText={fieldErrors.confirmPassword}
                disabled={submitting}
                margin="normal"
                required
                size="small"
                slotProps={{
                  input: {
                    endAdornment: (
                      <InputAdornment position="end">
                        <IconButton
                          aria-label={showConfirmPassword ? 'Hide confirm password' : 'Show confirm password'}
                          onClick={() => setShowConfirmPassword((prev) => !prev)}
                          onMouseDown={(e) => e.preventDefault()}
                          edge="end"
                          size="small"
                          disabled={submitting}
                        >
                          {showConfirmPassword ? <VisibilityOff fontSize="small" /> : <Visibility fontSize="small" />}
                        </IconButton>
                      </InputAdornment>
                    ),
                  },
                }}
              />

              <Box sx={{ mt: 1.5, mb: 2, p: 1.5, bgcolor: '#f8fafc', borderRadius: 1.5 }}>
                <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 600 }}>
                  Password Requirements
                </Typography>
                <List dense disablePadding sx={{ mt: 0.5 }}>
                  {PASSWORD_RULES.map((rule) => {
                    const met = rule.test(password);
                    return (
                      <ListItem key={rule.id} disableGutters sx={{ py: 0.2 }}>
                        <ListItemIcon sx={{ minWidth: 24 }}>
                          {met ? (
                            <CheckCircleIcon fontSize="inherit" color="success" />
                          ) : (
                            <RadioButtonUncheckedIcon fontSize="inherit" color="disabled" />
                          )}
                        </ListItemIcon>
                        <ListItemText
                          primary={rule.label}
                          primaryTypographyProps={{
                            variant: 'caption',
                            color: met ? 'success.main' : 'text.secondary',
                          }}
                        />
                      </ListItem>
                    );
                  })}
                </List>
              </Box>

              <Button
                type="submit"
                fullWidth
                variant="contained"
                color="primary"
                size="large"
                disabled={submitting}
                sx={{ mt: 1, mb: 2, py: 1.2 }}
              >
                {submitting ? (
                  <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                    <CircularProgress size={20} color="inherit" />
                    <span>Activating Account...</span>
                  </Box>
                ) : (
                  'Activate Account'
                )}
              </Button>
            </Box>
          )}

          <Divider sx={{ my: 2 }} />

          <Box sx={{ textAlign: 'center' }}>
            <Button
              variant="text"
              size="small"
              onClick={() => navigate('/customer/login')}
              disabled={submitting}
            >
              Back to Customer Login
            </Button>
          </Box>
        </CardContent>
      </Card>
    </Box>
  );
}
