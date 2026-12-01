import { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  TextField,
  Button,
  Alert,
  Box,
  CircularProgress,
  MenuItem,
  Typography,
} from '@mui/material';
import { searchCustomers } from '../../services/api';

const ACCOUNT_TYPES = [
  { value: 'CHECKING', label: 'Checking' },
  { value: 'SAVINGS', label: 'Savings' },
  { value: 'MONEY_MARKET', label: 'Money Market' },
  { value: 'CERTIFICATE_OF_DEPOSIT', label: 'Certificate of Deposit' },
];

const CURRENCIES = ['USD', 'EUR', 'GBP', 'INR', 'CAD'];

export default function CreateAccountDialog({ open, onClose, onSubmit }) {
  const [customers, setCustomers] = useState([]);
  const [loadingCustomers, setLoadingCustomers] = useState(false);
  const [customersError, setCustomersError] = useState('');

  const [customerId, setCustomerId] = useState('');
  const [accountType, setAccountType] = useState('CHECKING');
  const [currency, setCurrency] = useState('USD');
  const [initialBalance, setInitialBalance] = useState('0.00');
  const [fieldErrors, setFieldErrors] = useState({
    customerId: '',
    accountType: '',
    currency: '',
    initialBalance: '',
  });
  const [submitError, setSubmitError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!open) return undefined;

    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setLoadingCustomers(true);
          setCustomersError('');
        }
        return searchCustomers({ page: 0, size: 100 });
      })
      .then((data) => {
        if (!isMounted) return;
        const allCustomers = Array.isArray(data?.content) ? data.content : [];
        setCustomers(allCustomers.filter((c) => c.status === 'ACTIVE'));
      })
      .catch((err) => {
        if (isMounted) {
          setCustomersError(
            err?.response?.data?.message ||
              err?.message ||
              'Failed to load eligible customers.'
          );
        }
      })
      .finally(() => {
        if (isMounted) setLoadingCustomers(false);
      });

    return () => {
      isMounted = false;
    };
  }, [open]);

  const validateForm = () => {
    const errors = {
      customerId: '',
      accountType: '',
      currency: '',
      initialBalance: '',
    };

    if (!customerId) {
      errors.customerId = 'Please select an active customer.';
    }
    if (!accountType) {
      errors.accountType = 'Account type is required.';
    }
    if (!currency || !/^[A-Za-z]{3}$/.test(currency.trim())) {
      errors.currency = 'Currency must be a 3-letter ISO code.';
    }

    const trimmedBalance = String(initialBalance).trim();
    if (trimmedBalance !== '') {
      const parsed = Number(trimmedBalance);
      if (Number.isNaN(parsed) || parsed < 0) {
        errors.initialBalance = 'Initial balance must be zero or positive.';
      } else if (!/^\d+(\.\d{1,2})?$/.test(trimmedBalance)) {
        errors.initialBalance = 'Initial balance can have at most 2 decimal places.';
      }
    }

    setFieldErrors(errors);
    return !Object.values(errors).some(Boolean);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (submitting) return;

    setSubmitError('');
    if (!validateForm()) return;

    setSubmitting(true);
    try {
      const trimmedBalance = String(initialBalance).trim();
      await onSubmit({
        customerId: Number(customerId),
        accountType,
        currency: currency.trim().toUpperCase(),
        initialBalance: trimmedBalance === '' ? 0 : Number(trimmedBalance),
      });
    } catch (err) {
      const serverData = err?.response?.data;
      if (serverData?.fieldErrors && typeof serverData.fieldErrors === 'object') {
        setFieldErrors((prev) => ({ ...prev, ...serverData.fieldErrors }));
      }
      setSubmitError(
        serverData?.message ||
          err?.message ||
          'Unable to create bank account. Please try again.'
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Dialog open={open} onClose={submitting ? undefined : onClose} fullWidth maxWidth="sm">
      <DialogTitle sx={{ fontWeight: 700 }}>Create Bank Account</DialogTitle>
      <Box component="form" onSubmit={handleSubmit} noValidate>
        <DialogContent dividers>
          {customersError && (
            <Alert severity="error" sx={{ mb: 2 }}>
              {customersError}
            </Alert>
          )}
          {submitError && (
            <Alert severity="error" sx={{ mb: 2 }} role="alert">
              {submitError}
            </Alert>
          )}

          <TextField
            select
            fullWidth
            label="Customer"
            name="customerId"
            value={customerId}
            onChange={(e) => {
              setCustomerId(e.target.value);
              if (fieldErrors.customerId) setFieldErrors((p) => ({ ...p, customerId: '' }));
            }}
            error={Boolean(fieldErrors.customerId)}
            helperText={
              fieldErrors.customerId ||
              (loadingCustomers
                ? 'Loading active customers...'
                : customers.length === 0
                  ? 'No active customers available'
                  : 'Select an active customer')
            }
            disabled={submitting || loadingCustomers}
            required
            margin="normal"
            size="small"
          >
            {customers.map((c) => (
              <MenuItem key={c.id} value={String(c.id)}>
                #{c.id} — {c.firstName} {c.lastName} ({c.email})
              </MenuItem>
            ))}
          </TextField>

          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2, mt: 1 }}>
            <TextField
              select
              fullWidth
              label="Account Type"
              name="accountType"
              value={accountType}
              onChange={(e) => {
                setAccountType(e.target.value);
                if (fieldErrors.accountType) setFieldErrors((p) => ({ ...p, accountType: '' }));
              }}
              error={Boolean(fieldErrors.accountType)}
              helperText={fieldErrors.accountType}
              disabled={submitting}
              required
              size="small"
            >
              {ACCOUNT_TYPES.map((t) => (
                <MenuItem key={t.value} value={t.value}>
                  {t.label}
                </MenuItem>
              ))}
            </TextField>

            <TextField
              select
              fullWidth
              label="Currency"
              name="currency"
              value={currency}
              onChange={(e) => {
                setCurrency(e.target.value);
                if (fieldErrors.currency) setFieldErrors((p) => ({ ...p, currency: '' }));
              }}
              error={Boolean(fieldErrors.currency)}
              helperText={fieldErrors.currency}
              disabled={submitting}
              required
              size="small"
            >
              {CURRENCIES.map((code) => (
                <MenuItem key={code} value={code}>
                  {code}
                </MenuItem>
              ))}
            </TextField>
          </Box>

          <TextField
            fullWidth
            label="Initial Balance"
            name="initialBalance"
            type="number"
            slotProps={{ htmlInput: { min: 0, step: '0.01' } }}
            value={initialBalance}
            onChange={(e) => {
              setInitialBalance(e.target.value);
              if (fieldErrors.initialBalance) setFieldErrors((p) => ({ ...p, initialBalance: '' }));
            }}
            error={Boolean(fieldErrors.initialBalance)}
            helperText={fieldErrors.initialBalance || 'Must be 0.00 or higher'}
            disabled={submitting}
            margin="normal"
            size="small"
          />

          <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mt: 1 }}>
            A unique account number will be generated automatically and the account will start in ACTIVE status.
          </Typography>
        </DialogContent>

        <DialogActions sx={{ px: 3, py: 2 }}>
          <Button onClick={onClose} disabled={submitting} color="inherit">
            Cancel
          </Button>
          <Button
            type="submit"
            variant="contained"
            color="secondary"
            disabled={submitting || loadingCustomers || customers.length === 0}
          >
            {submitting ? (
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                <CircularProgress size={18} color="inherit" />
                <span>Creating...</span>
              </Box>
            ) : (
              'Create Account'
            )}
          </Button>
        </DialogActions>
      </Box>
    </Dialog>
  );
}
