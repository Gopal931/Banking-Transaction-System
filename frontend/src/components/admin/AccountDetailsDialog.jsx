import { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  Typography,
  Box,
  Chip,
  Divider,
  CircularProgress,
  Alert,
  MenuItem,
  TextField,
} from '@mui/material';
import { getAccountById, updateAccountStatus } from '../../services/api';

const ALLOWED_TRANSITIONS = {
  ACTIVE: ['DORMANT', 'FROZEN', 'CLOSED'],
  DORMANT: ['ACTIVE', 'FROZEN', 'CLOSED'],
  FROZEN: ['ACTIVE', 'CLOSED'],
  CLOSED: [],
};

function getStatusColor(status) {
  switch (status) {
    case 'ACTIVE':
      return 'success';
    case 'FROZEN':
      return 'warning';
    case 'DORMANT':
      return 'info';
    case 'CLOSED':
      return 'error';
    default:
      return 'default';
  }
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

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString();
}

export default function AccountDetailsDialog({
  open,
  accountId,
  onClose,
  onStatusUpdated,
}) {
  const [account, setAccount] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const [nextStatus, setNextStatus] = useState('');
  const [updatingStatus, setUpdatingStatus] = useState(false);
  const [statusError, setStatusError] = useState('');

  useEffect(() => {
    if (!open || !accountId) return undefined;

    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setLoading(true);
          setError('');
          setStatusError('');
          setNextStatus('');
        }
        return getAccountById(accountId);
      })
      .then((data) => {
        if (isMounted) {
          setAccount(data);
        }
      })
      .catch((err) => {
        if (isMounted) {
          setError(
            err?.response?.data?.message ||
              err?.message ||
              'Failed to load account details.'
          );
        }
      })
      .finally(() => {
        if (isMounted) setLoading(false);
      });

    return () => {
      isMounted = false;
    };
  }, [open, accountId]);

  const allowedTargets = account ? ALLOWED_TRANSITIONS[account.status] || [] : [];

  const handleUpdateStatus = async () => {
    if (!account || !nextStatus || updatingStatus) return;
    setUpdatingStatus(true);
    setStatusError('');
    try {
      const updated = await updateAccountStatus(account.id, nextStatus);
      setAccount(updated);
      setNextStatus('');
      if (onStatusUpdated) {
        await onStatusUpdated(updated);
      }
    } catch (err) {
      setStatusError(
        err?.response?.data?.message ||
          err?.message ||
          'Failed to update account status.'
      );
    } finally {
      setUpdatingStatus(false);
    }
  };

  return (
    <Dialog open={open} onClose={updatingStatus ? undefined : onClose} fullWidth maxWidth="sm">
      <DialogTitle sx={{ fontWeight: 700, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span>Account Details</span>
        {account?.status && (
          <Chip label={account.status} size="small" color={getStatusColor(account.status)} />
        )}
      </DialogTitle>

      <DialogContent dividers>
        {loading && (
          <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', py: 5, gap: 2 }}>
            <CircularProgress size={26} color="secondary" />
            <Typography variant="body2" color="text.secondary">
              Loading account details...
            </Typography>
          </Box>
        )}

        {!loading && error && <Alert severity="error">{error}</Alert>}

        {!loading && !error && account && (
          <Box>
            <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2, mb: 3 }}>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Account Number
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 700 }}>
                  {account.accountNumber}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Account Type
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 600 }}>
                  {account.accountType}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Customer
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 600 }}>
                  {account.customerName ? `${account.customerName} (#${account.customerId})` : `#${account.customerId}`}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Balance
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 700 }}>
                  {formatMoney(account.balance, account.currency)} ({account.currency})
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Created At
                </Typography>
                <Typography variant="body2">{formatDateTime(account.createdAt)}</Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Last Updated
                </Typography>
                <Typography variant="body2">{formatDateTime(account.updatedAt)}</Typography>
              </Box>
            </Box>

            <Divider sx={{ my: 2 }} />

            <Typography variant="subtitle2" sx={{ fontWeight: 700, mb: 1.5 }}>
              Status Management
            </Typography>

            {statusError && (
              <Alert severity="error" sx={{ mb: 2 }} role="alert">
                {statusError}
              </Alert>
            )}

            {allowedTargets.length === 0 ? (
              <Alert severity="info">
                Account is in terminal status <strong>{account.status}</strong> and cannot be transitioned further.
              </Alert>
            ) : (
              <Box sx={{ display: 'flex', gap: 1.5, alignItems: 'center', flexWrap: 'wrap' }}>
                <TextField
                  select
                  size="small"
                  label="Transition To"
                  value={nextStatus}
                  onChange={(e) => setNextStatus(e.target.value)}
                  disabled={updatingStatus}
                  sx={{ minWidth: 200 }}
                >
                  {allowedTargets.map((target) => (
                    <MenuItem key={target} value={target}>
                      {target}
                    </MenuItem>
                  ))}
                </TextField>
                <Button
                  variant="contained"
                  color="secondary"
                  disabled={!nextStatus || updatingStatus}
                  onClick={handleUpdateStatus}
                >
                  {updatingStatus ? 'Updating...' : 'Update Status'}
                </Button>
              </Box>
            )}
          </Box>
        )}
      </DialogContent>

      <DialogActions sx={{ px: 3, py: 2 }}>
        <Button onClick={onClose} disabled={updatingStatus} color="inherit">
          Close
        </Button>
      </DialogActions>
    </Dialog>
  );
}
