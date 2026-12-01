import { useState } from 'react';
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
  Divider,
} from '@mui/material';
import { depositFunds, withdrawFunds } from '../../services/api';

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

function generateIdempotencyKey(prefix) {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

export default function AccountOperationDialog({
  open,
  mode = 'deposit',
  accounts = [],
  initialAccountId = '',
  onClose,
  onSuccess,
}) {
  const isWithdraw = mode === 'withdraw';
  const activeAccounts = accounts.filter((acc) => acc.status === 'ACTIVE');

  const [accountId, setAccountId] = useState(() => {
    if (initialAccountId && activeAccounts.some((a) => String(a.id) === String(initialAccountId))) {
      return String(initialAccountId);
    }
    return activeAccounts[0] ? String(activeAccounts[0].id) : '';
  });
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [fieldErrors, setFieldErrors] = useState({ accountId: '', amount: '', description: '' });
  const [confirmStep, setConfirmStep] = useState(false);
  const [idempotencyKey, setIdempotencyKey] = useState(() =>
    generateIdempotencyKey(isWithdraw ? 'wd' : 'dep')
  );
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState('');

  const selectedAccount = activeAccounts.find((a) => String(a.id) === String(accountId)) || null;

  const validate = () => {
    const errors = { accountId: '', amount: '', description: '' };
    if (!selectedAccount) {
      errors.accountId = 'Please select an active account.';
    }

    const trimmedAmount = String(amount).trim();
    const numericAmount = Number(trimmedAmount);
    if (!trimmedAmount) {
      errors.amount = 'Amount is required.';
    } else if (Number.isNaN(numericAmount) || numericAmount <= 0) {
      errors.amount = 'Amount must be greater than zero.';
    } else if (!/^\d+(\.\d{1,2})?$/.test(trimmedAmount)) {
      errors.amount = 'Amount can have at most 2 decimal places.';
    } else if (isWithdraw && selectedAccount && numericAmount > Number(selectedAccount.balance ?? 0)) {
      errors.amount = `Insufficient balance (available: ${formatMoney(selectedAccount.balance, selectedAccount.currency)}).`;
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
    if (!validate()) return;
    setConfirmStep(true);
  };

  const handleConfirmSubmit = async () => {
    if (submitting || !selectedAccount) return;
    setSubmitting(true);
    setSubmitError('');

    const payload = {
      accountId: selectedAccount.id,
      amount: Number(String(amount).trim()),
      description: description.trim() || undefined,
    };

    try {
      const txResult = isWithdraw
        ? await withdrawFunds(payload, idempotencyKey)
        : await depositFunds(payload, idempotencyKey);
      if (onSuccess) {
        await onSuccess(txResult);
      }
      onClose();
    } catch (err) {
      const serverData = err?.response?.data;
      setSubmitError(
        serverData?.message ||
          err?.message ||
          `Unable to complete ${isWithdraw ? 'withdrawal' : 'deposit'}.`
      );
      setConfirmStep(false);
    } finally {
      setSubmitting(false);
    }
  };

  const resetIdempotency = () => {
    setIdempotencyKey(generateIdempotencyKey(isWithdraw ? 'wd' : 'dep'));
    if (submitError) setSubmitError('');
  };

  const numericAmount = Number(String(amount).trim() || 0);
  const projectedBalance = selectedAccount
    ? isWithdraw
      ? Number(selectedAccount.balance ?? 0) - numericAmount
      : Number(selectedAccount.balance ?? 0) + numericAmount
    : 0;

  return (
    <Dialog open={open} onClose={submitting ? undefined : onClose} fullWidth maxWidth="sm">
      <DialogTitle sx={{ fontWeight: 700 }}>
        {isWithdraw ? 'Withdraw Funds' : 'Deposit Funds'}
      </DialogTitle>

      {!confirmStep ? (
        <Box component="form" onSubmit={handleReview} noValidate>
          <DialogContent dividers>
            {submitError && (
              <Alert severity="error" sx={{ mb: 2 }} role="alert">
                {submitError}
              </Alert>
            )}

            <TextField
              select
              fullWidth
              label="Account"
              value={accountId}
              onChange={(e) => {
                setAccountId(e.target.value);
                resetIdempotency();
                if (fieldErrors.accountId) setFieldErrors((p) => ({ ...p, accountId: '' }));
              }}
              error={Boolean(fieldErrors.accountId)}
              helperText={fieldErrors.accountId}
              disabled={submitting || activeAccounts.length === 0}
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

            {selectedAccount && (
              <Alert severity="info" sx={{ my: 1.5 }}>
                Available Balance:{' '}
                <strong>{formatMoney(selectedAccount.balance, selectedAccount.currency)}</strong>
              </Alert>
            )}

            <TextField
              fullWidth
              label="Amount"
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
          </DialogContent>

          <DialogActions sx={{ px: 3, py: 2 }}>
            <Button onClick={onClose} disabled={submitting} color="inherit">
              Cancel
            </Button>
            <Button
              type="submit"
              variant="contained"
              color="primary"
              disabled={submitting || !selectedAccount}
            >
              Review {isWithdraw ? 'Withdrawal' : 'Deposit'}
            </Button>
          </DialogActions>
        </Box>
      ) : (
        <>
          <DialogContent dividers>
            <Alert severity="warning" sx={{ mb: 2 }}>
              Please review and confirm the transaction details below.
            </Alert>
            <Box sx={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 2 }}>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Operation
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 700 }}>
                  {isWithdraw ? 'Withdrawal' : 'Deposit'}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Account
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 600 }}>
                  {selectedAccount?.accountType} ({maskAccountNumber(selectedAccount?.accountNumber)})
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Amount
                </Typography>
                <Typography variant="h6" sx={{ fontWeight: 700, color: 'primary.main' }}>
                  {formatMoney(numericAmount, selectedAccount?.currency)}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Projected Balance
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 600 }}>
                  {formatMoney(projectedBalance, selectedAccount?.currency)}
                </Typography>
              </Box>
            </Box>
            {description.trim() && (
              <>
                <Divider sx={{ my: 2 }} />
                <Typography variant="caption" color="text.secondary">
                  Description
                </Typography>
                <Typography variant="body2">{description.trim()}</Typography>
              </>
            )}
          </DialogContent>
          <DialogActions sx={{ px: 3, py: 2 }}>
            <Button onClick={() => setConfirmStep(false)} disabled={submitting} color="inherit">
              Back
            </Button>
            <Button
              variant="contained"
              color="primary"
              onClick={handleConfirmSubmit}
              disabled={submitting}
            >
              {submitting ? (
                <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                  <CircularProgress size={18} color="inherit" />
                  <span>Processing...</span>
                </Box>
              ) : (
                `Confirm ${isWithdraw ? 'Withdrawal' : 'Deposit'}`
              )}
            </Button>
          </DialogActions>
        </>
      )}
    </Dialog>
  );
}
