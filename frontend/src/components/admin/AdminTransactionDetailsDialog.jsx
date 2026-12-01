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
} from '@mui/material';
import { getTransactionById } from '../../services/api';

function getStatusColor(status) {
  switch (status) {
    case 'SUCCESS':
      return 'success';
    case 'PENDING':
      return 'warning';
    case 'FAILED':
      return 'error';
    case 'REVERSED':
      return 'info';
    default:
      return 'default';
  }
}

function getTypeColor(type) {
  switch (type) {
    case 'DEPOSIT':
      return 'success';
    case 'WITHDRAWAL':
      return 'warning';
    case 'TRANSFER':
      return 'primary';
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

export default function AdminTransactionDetailsDialog({ open, transaction, onClose }) {
  const [details, setDetails] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [reloadTick, setReloadTick] = useState(0);

  const transactionId = transaction?.id;

  useEffect(() => {
    if (!open || !transactionId) {
      return undefined;
    }

    let cancelled = false;
    getTransactionById(transactionId)
      .then((fresh) => {
        if (!cancelled) {
          setDetails(fresh);
          setError('');
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(
            err?.response?.data?.message ||
              err?.message ||
              'Failed to load latest transaction details.'
          );
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [open, transactionId, reloadTick]);

  const handleRetry = () => {
    setLoading(true);
    setError('');
    setReloadTick((prev) => prev + 1);
  };

  const tx =
    details && transaction && details.id === transaction.id
      ? { ...transaction, ...details }
      : transaction;

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Transaction Details</DialogTitle>
      <DialogContent dividers>
        {loading && !tx ? (
          <Box sx={{ display: 'flex', justifyContent: 'center', py: 4 }}>
            <CircularProgress />
          </Box>
        ) : (
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
            {error && (
              <Alert
                severity="warning"
                action={
                  <Button color="inherit" size="small" onClick={handleRetry} disabled={loading}>
                    Retry
                  </Button>
                }
              >
                {error}
              </Alert>
            )}

            {tx && (
              <>
                <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 1 }}>
                  <Box>
                    <Typography variant="caption" color="text.secondary">
                      Transaction Reference
                    </Typography>
                    <Typography variant="subtitle1" sx={{ fontWeight: 700, fontFamily: 'monospace' }}>
                      {tx.transactionReference || '—'}
                    </Typography>
                  </Box>
                  <Box sx={{ display: 'flex', gap: 1 }}>
                    <Chip
                      label={tx.transactionType || 'UNKNOWN'}
                      size="small"
                      color={getTypeColor(tx.transactionType)}
                      variant="outlined"
                    />
                    <Chip
                      label={tx.status || 'UNKNOWN'}
                      size="small"
                      color={getStatusColor(tx.status)}
                    />
                  </Box>
                </Box>

                <Divider />

                <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
                  <Box>
                    <Typography variant="caption" color="text.secondary">
                      Transaction ID
                    </Typography>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>
                      #{tx.id}
                    </Typography>
                  </Box>
                  <Box>
                    <Typography variant="caption" color="text.secondary">
                      Amount
                    </Typography>
                    <Typography variant="h6" sx={{ fontWeight: 700 }}>
                      {formatMoney(tx.amount, tx.currency)}
                    </Typography>
                  </Box>
                  <Box>
                    <Typography variant="caption" color="text.secondary">
                      Currency
                    </Typography>
                    <Typography variant="body2">{tx.currency || 'USD'}</Typography>
                  </Box>
                  <Box>
                    <Typography variant="caption" color="text.secondary">
                      Timestamp
                    </Typography>
                    <Typography variant="body2">{formatDateTime(tx.createdAt)}</Typography>
                  </Box>
                </Box>

                <Divider />

                <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
                  <Box>
                    <Typography variant="caption" color="text.secondary">
                      Source Account
                    </Typography>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>
                      {tx.sourceAccountNumber || (tx.sourceAccountId ? `Account #${tx.sourceAccountId}` : '— (External / Cash)')}
                    </Typography>
                    {tx.sourceCustomerName && (
                      <Typography variant="caption" color="text.secondary">
                        Customer: {tx.sourceCustomerName}
                      </Typography>
                    )}
                  </Box>
                  <Box>
                    <Typography variant="caption" color="text.secondary">
                      Destination Account
                    </Typography>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>
                      {tx.targetAccountNumber || (tx.targetAccountId ? `Account #${tx.targetAccountId}` : '— (External / Cash)')}
                    </Typography>
                    {tx.targetCustomerName && (
                      <Typography variant="caption" color="text.secondary">
                        Customer: {tx.targetCustomerName}
                      </Typography>
                    )}
                  </Box>
                </Box>

                <Box>
                  <Typography variant="caption" color="text.secondary">
                    Description
                  </Typography>
                  <Typography variant="body2">{tx.description || '—'}</Typography>
                </Box>
              </>
            )}
          </Box>
        )}
      </DialogContent>
      <DialogActions sx={{ px: 3, py: 2 }}>
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}
