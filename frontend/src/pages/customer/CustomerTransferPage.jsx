import { useEffect, useState, useCallback } from 'react';
import {
  Box,
  Card,
  CardContent,
  Typography,
  Alert,
  CircularProgress,
  Button,
  TextField,
  MenuItem,
  Divider,
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  ToggleButton,
  ToggleButtonGroup,
} from '@mui/material';
import { useNavigate } from 'react-router-dom';
import SwapHorizIcon from '@mui/icons-material/SwapHoriz';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import { getMyAccounts, transferFunds } from '../../services/api';

function maskAccountNumber(accountNumber) {
  if (!accountNumber) return '••••';
  const str = String(accountNumber);
  return str.length <= 4 ? str : `•••• ${str.slice(-4)}`;
}

function formatMoney(amount, currency = 'USD') {
  const numeric = Number(amount ?? 0);
  if (Number.isNaN(numeric)) return `${currency} 0.00`;
  try {
    return new Intl.NumberFormat('en-US', { style: 'currency', currency }).format(numeric);
  } catch {
    return `${currency} ${numeric.toFixed(2)}`;
  }
}

function generateIdempotencyKey() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `xfer-${crypto.randomUUID()}`;
  }
  return `xfer-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

export default function CustomerTransferPage() {
  const navigate = useNavigate();
  const [accounts, setAccounts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');

  const [sourceAccountId, setSourceAccountId] = useState('');
  const [destinationMode, setDestinationMode] = useState('own');
  const [targetAccountId, setTargetAccountId] = useState('');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');

  const [fieldErrors, setFieldErrors] = useState({
    sourceAccountId: '',
    targetAccountId: '',
    amount: '',
    description: '',
  });
  const [submitError, setSubmitError] = useState('');
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [idempotencyKey, setIdempotencyKey] = useState(generateIdempotencyKey);
  const [txReceipt, setTxReceipt] = useState(null);

  const loadAccounts = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const list = await getMyAccounts();
      const safeList = Array.isArray(list) ? list : [];
      setAccounts(safeList);

      const active = safeList.filter((a) => a.status === 'ACTIVE');
      setSourceAccountId((prev) => {
        if (prev && active.some((a) => String(a.id) === String(prev))) {
          return prev;
        }
        return active[0] ? String(active[0].id) : '';
      });
      if (active.length < 2) {
        setDestinationMode('external');
      }
    } catch (err) {
      setLoadError(err?.response?.data?.message || err?.message || 'Unable to load accounts.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setLoading(true);
          setLoadError('');
        }
        return getMyAccounts();
      })
      .then((list) => {
        if (!isMounted) return;
        const safeList = Array.isArray(list) ? list : [];
        setAccounts(safeList);
        const active = safeList.filter((a) => a.status === 'ACTIVE');
        if (active[0]) {
          setSourceAccountId(String(active[0].id));
        }
        if (active.length < 2) {
          setDestinationMode('external');
        }
      })
      .catch((err) => {
        if (isMounted) {
          setLoadError(err?.response?.data?.message || err?.message || 'Unable to load accounts.');
        }
      })
      .finally(() => {
        if (isMounted) setLoading(false);
      });

    return () => {
      isMounted = false;
    };
  }, []);

  const activeAccounts = accounts.filter((acc) => acc.status === 'ACTIVE');
  const sourceAccount = activeAccounts.find((a) => String(a.id) === String(sourceAccountId)) || null;
  const ownTargetOptions = activeAccounts.filter((a) => String(a.id) !== String(sourceAccountId));
  const selectedOwnTarget = ownTargetOptions.find((a) => String(a.id) === String(targetAccountId)) || null;

  const resetIdempotency = () => {
    setIdempotencyKey(generateIdempotencyKey());
    if (submitError) setSubmitError('');
  };

  const validate = () => {
    const errors = {
      sourceAccountId: '',
      targetAccountId: '',
      amount: '',
      description: '',
    };

    if (!sourceAccount) {
      errors.sourceAccountId = 'Select an active source account.';
    }

    const numericTargetId = Number(String(targetAccountId).trim());
    if (!String(targetAccountId).trim() || Number.isNaN(numericTargetId) || !Number.isInteger(numericTargetId) || numericTargetId <= 0) {
      errors.targetAccountId =
        destinationMode === 'own'
          ? 'Select a destination account.'
          : 'Enter a valid numeric destination account ID.';
    } else if (sourceAccount && numericTargetId === sourceAccount.id) {
      errors.targetAccountId = 'Source and destination accounts must be different.';
    }

    const trimmedAmount = String(amount).trim();
    const numericAmount = Number(trimmedAmount);
    if (!trimmedAmount) {
      errors.amount = 'Transfer amount is required.';
    } else if (Number.isNaN(numericAmount) || numericAmount <= 0) {
      errors.amount = 'Amount must be greater than zero.';
    } else if (!/^\d+(\.\d{1,2})?$/.test(trimmedAmount)) {
      errors.amount = 'Amount can have at most 2 decimal places.';
    }

    if (description.trim().length > 255) {
      errors.description = 'Description must not exceed 255 characters.';
    }

    setFieldErrors(errors);
    return !Object.values(errors).some(Boolean);
  };

  const handleReview = (e) => {
    e.preventDefault();
    setSubmitError('');
    setTxReceipt(null);
    if (!validate()) return;
    setConfirmOpen(true);
  };

  const handleConfirmTransfer = async () => {
    if (submitting || !sourceAccount) return;
    setSubmitting(true);
    setSubmitError('');

    try {
      const result = await transferFunds(
        {
          sourceAccountId: sourceAccount.id,
          targetAccountId: Number(String(targetAccountId).trim()),
          amount: Number(String(amount).trim()),
          description: description.trim() || undefined,
        },
        idempotencyKey
      );
      setConfirmOpen(false);
      setTxReceipt(result);
      setAmount('');
      setDescription('');
      setIdempotencyKey(generateIdempotencyKey());
      await loadAccounts();
    } catch (err) {
      setConfirmOpen(false);
      setSubmitError(
        err?.response?.data?.message ||
          err?.message ||
          'Unable to complete transfer. Please try again.'
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Box sx={{ maxWidth: 800, mx: 'auto' }}>
      <Box sx={{ mb: 3 }}>
        <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
          Fund Transfer
        </Typography>
        <Typography variant="body2" color="text.secondary">
          Transfer funds atomically from your active bank account
        </Typography>
      </Box>

      {loadError && (
        <Alert
          severity="error"
          sx={{ mb: 3 }}
          action={
            <Button color="inherit" size="small" onClick={loadAccounts}>
              Retry
            </Button>
          }
        >
          {loadError}
        </Alert>
      )}

      <Card>
        <CardContent sx={{ p: { xs: 2.5, sm: 3.5 } }}>
          {loading ? (
            <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', py: 6, gap: 2 }}>
              <CircularProgress color="primary" />
              <Typography variant="body2" color="text.secondary">
                Loading your accounts...
              </Typography>
            </Box>
          ) : activeAccounts.length === 0 ? (
            <Box sx={{ textAlign: 'center', py: 4 }}>
              <SwapHorizIcon sx={{ fontSize: 52, color: 'text.disabled', mb: 1.5 }} />
              <Typography variant="h6" sx={{ fontWeight: 600, mb: 1 }}>
                Transfers Unavailable
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 500, mx: 'auto', mb: 3 }}>
                No active bank account is assigned to your profile yet. Fund transfers will become available once an administrator creates and activates an account for you.
              </Typography>
              <Button variant="outlined" startIcon={<ArrowBackIcon />} onClick={() => navigate('/customer/dashboard')}>
                Back to Dashboard
              </Button>
            </Box>
          ) : (
            <Box component="form" onSubmit={handleReview} noValidate>
              {txReceipt && (
                <Alert
                  severity="success"
                  icon={<CheckCircleIcon />}
                  sx={{ mb: 3 }}
                  action={
                    <Button
                      color="inherit"
                      size="small"
                      onClick={() => navigate(`/customer/transactions?accountId=${sourceAccount?.id || ''}`)}
                    >
                      View History
                    </Button>
                  }
                >
                  Transfer completed! Reference: <strong>{txReceipt.transactionReference}</strong> (Status:{' '}
                  <strong>{txReceipt.status}</strong>, New Balance:{' '}
                  <strong>{formatMoney(txReceipt.updatedBalance, txReceipt.currency)}</strong>).
                </Alert>
              )}

              {submitError && (
                <Alert severity="error" sx={{ mb: 3 }} role="alert">
                  {submitError}
                </Alert>
              )}

              <TextField
                select
                fullWidth
                label="From (Source Account)"
                value={sourceAccountId}
                onChange={(e) => {
                  const nextSrc = e.target.value;
                  setSourceAccountId(nextSrc);
                  if (String(targetAccountId) === String(nextSrc)) {
                    setTargetAccountId('');
                  }
                  resetIdempotency();
                  if (fieldErrors.sourceAccountId) setFieldErrors((p) => ({ ...p, sourceAccountId: '' }));
                }}
                error={Boolean(fieldErrors.sourceAccountId)}
                helperText={fieldErrors.sourceAccountId}
                disabled={submitting}
                required
                margin="normal"
                size="small"
              >
                {activeAccounts.map((acc) => (
                  <MenuItem key={acc.id} value={String(acc.id)}>
                    {acc.accountType} ({maskAccountNumber(acc.accountNumber)}) —{' '}
                    {formatMoney(acc.balance, acc.currency)}
                  </MenuItem>
                ))}
              </TextField>

              {sourceAccount && (
                <Alert severity="info" sx={{ my: 1.5 }}>
                  Available Balance:{' '}
                  <strong>{formatMoney(sourceAccount.balance, sourceAccount.currency)}</strong>
                </Alert>
              )}

              {sourceAccount &&
                Number(amount) > Number(sourceAccount.balance ?? 0) && (
                  <Alert severity="warning" sx={{ mb: 1.5 }}>
                    Entered amount exceeds available balance ({formatMoney(sourceAccount.balance, sourceAccount.currency)}).
                    Submitting will be rejected by the server and logged in Failed Transaction History.
                  </Alert>
                )}

              {ownTargetOptions.length > 0 && (
                <Box sx={{ mt: 2, mb: 1 }}>
                  <Typography variant="caption" color="text.secondary" sx={{ display: 'block', mb: 0.75 }}>
                    Destination Type
                  </Typography>
                  <ToggleButtonGroup
                    size="small"
                    exclusive
                    value={destinationMode}
                    onChange={(_, nextMode) => {
                      if (!nextMode) return;
                      setDestinationMode(nextMode);
                      setTargetAccountId('');
                      resetIdempotency();
                      setFieldErrors((p) => ({ ...p, targetAccountId: '' }));
                    }}
                    disabled={submitting}
                  >
                    <ToggleButton value="own">My Other Account</ToggleButton>
                    <ToggleButton value="external">Another Account ID</ToggleButton>
                  </ToggleButtonGroup>
                </Box>
              )}

              {destinationMode === 'own' && ownTargetOptions.length > 0 ? (
                <TextField
                  select
                  fullWidth
                  label="To (Destination Account)"
                  value={targetAccountId}
                  onChange={(e) => {
                    setTargetAccountId(e.target.value);
                    resetIdempotency();
                    if (fieldErrors.targetAccountId) setFieldErrors((p) => ({ ...p, targetAccountId: '' }));
                  }}
                  error={Boolean(fieldErrors.targetAccountId)}
                  helperText={fieldErrors.targetAccountId}
                  disabled={submitting}
                  required
                  margin="normal"
                  size="small"
                >
                  {ownTargetOptions.map((acc) => (
                    <MenuItem key={acc.id} value={String(acc.id)}>
                      {acc.accountType} ({maskAccountNumber(acc.accountNumber)}) —{' '}
                      {formatMoney(acc.balance, acc.currency)}
                    </MenuItem>
                  ))}
                </TextField>
              ) : (
                <TextField
                  fullWidth
                  label="To (Destination Account ID)"
                  type="number"
                  slotProps={{ htmlInput: { min: 1, step: 1 } }}
                  value={targetAccountId}
                  onChange={(e) => {
                    setTargetAccountId(e.target.value);
                    resetIdempotency();
                    if (fieldErrors.targetAccountId) setFieldErrors((p) => ({ ...p, targetAccountId: '' }));
                  }}
                  error={Boolean(fieldErrors.targetAccountId)}
                  helperText={
                    fieldErrors.targetAccountId ||
                    'Enter the recipient active account ID (must match source currency)'
                  }
                  disabled={submitting}
                  required
                  margin="normal"
                  size="small"
                />
              )}

              <TextField
                fullWidth
                label="Transfer Amount"
                type="number"
                slotProps={{ htmlInput: { min: '0.01', step: '0.01' } }}
                value={amount}
                onChange={(e) => {
                  setAmount(e.target.value);
                  resetIdempotency();
                  if (fieldErrors.amount) setFieldErrors((p) => ({ ...p, amount: '' }));
                }}
                error={Boolean(fieldErrors.amount)}
                helperText={fieldErrors.amount || 'Enter an amount greater than 0.00'}
                disabled={submitting}
                required
                margin="normal"
                size="small"
              />

              <TextField
                fullWidth
                label="Description (Optional)"
                value={description}
                onChange={(e) => {
                  setDescription(e.target.value);
                  resetIdempotency();
                  if (fieldErrors.description) setFieldErrors((p) => ({ ...p, description: '' }));
                }}
                error={Boolean(fieldErrors.description)}
                helperText={fieldErrors.description}
                disabled={submitting}
                margin="normal"
                size="small"
              />

              <Box sx={{ display: 'flex', gap: 2, mt: 3, justifyContent: 'flex-end' }}>
                <Button
                  variant="outlined"
                  color="inherit"
                  onClick={() => navigate('/customer/dashboard')}
                  disabled={submitting}
                >
                  Cancel
                </Button>
                <Button
                  type="submit"
                  variant="contained"
                  color="secondary"
                  startIcon={<SwapHorizIcon />}
                  disabled={submitting}
                >
                  Review Transfer
                </Button>
              </Box>
            </Box>
          )}
        </CardContent>
      </Card>

      <Dialog open={confirmOpen} onClose={submitting ? undefined : () => setConfirmOpen(false)} fullWidth maxWidth="xs">
        <DialogTitle sx={{ fontWeight: 700 }}>Confirm Fund Transfer</DialogTitle>
        <DialogContent dividers>
          <Alert severity="warning" sx={{ mb: 2 }}>
            Please verify the transfer details before confirming.
          </Alert>
          <Box sx={{ display: 'grid', gap: 1.5 }}>
            <Box>
              <Typography variant="caption" color="text.secondary">
                From Account
              </Typography>
              <Typography variant="body2" sx={{ fontWeight: 600 }}>
                {sourceAccount?.accountType} ({maskAccountNumber(sourceAccount?.accountNumber)})
              </Typography>
            </Box>
            <Box>
              <Typography variant="caption" color="text.secondary">
                To Destination Account
              </Typography>
              <Typography variant="body2" sx={{ fontWeight: 600 }}>
                {selectedOwnTarget
                  ? `${selectedOwnTarget.accountType} (${maskAccountNumber(selectedOwnTarget.accountNumber)})`
                  : `Account #${targetAccountId}`}
              </Typography>
            </Box>
            <Divider />
            <Box>
              <Typography variant="caption" color="text.secondary">
                Amount
              </Typography>
              <Typography variant="h6" sx={{ fontWeight: 700, color: 'primary.main' }}>
                {formatMoney(Number(amount || 0), sourceAccount?.currency)}
              </Typography>
            </Box>
            {description.trim() && (
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Description
                </Typography>
                <Typography variant="body2">{description.trim()}</Typography>
              </Box>
            )}
          </Box>
        </DialogContent>
        <DialogActions sx={{ px: 3, py: 2 }}>
          <Button onClick={() => setConfirmOpen(false)} disabled={submitting} color="inherit">
            Back
          </Button>
          <Button
            variant="contained"
            color="secondary"
            onClick={handleConfirmTransfer}
            disabled={submitting}
          >
            {submitting ? (
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                <CircularProgress size={18} color="inherit" />
                <span>Transferring...</span>
              </Box>
            ) : (
              'Confirm Transfer'
            )}
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
