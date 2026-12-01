import { useEffect, useState, useCallback } from 'react';
import {
  Box,
  Card,
  CardContent,
  Typography,
  Chip,
  Alert,
  CircularProgress,
  Paper,
  Button,
  Divider,
  IconButton,
  Tooltip,
  Snackbar,
} from '@mui/material';
import { useNavigate } from 'react-router-dom';
import AccountBalanceIcon from '@mui/icons-material/AccountBalance';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import VisibilityIcon from '@mui/icons-material/Visibility';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLong';
import RefreshIcon from '@mui/icons-material/Refresh';
import ArrowDownwardIcon from '@mui/icons-material/ArrowDownward';
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward';
import { getMyAccounts } from '../../services/api';
import CustomerAccountDetailsDialog from '../../components/customer/CustomerAccountDetailsDialog';
import AccountOperationDialog from '../../components/customer/AccountOperationDialog';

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

export default function CustomerAccountsPage() {
  const navigate = useNavigate();
  const [accounts, setAccounts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [selectedAccountId, setSelectedAccountId] = useState(null);
  const [detailsOpen, setDetailsOpen] = useState(false);
  const [opDialog, setOpDialog] = useState({ open: false, mode: 'deposit', accountId: '' });
  const [successMessage, setSuccessMessage] = useState('');

  const loadAccounts = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const list = await getMyAccounts();
      setAccounts(Array.isArray(list) ? list : []);
    } catch (err) {
      setError(err?.response?.data?.message || err?.message || 'Unable to load accounts.');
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
          setError('');
        }
        return getMyAccounts();
      })
      .then((list) => {
        if (isMounted) {
          setAccounts(Array.isArray(list) ? list : []);
        }
      })
      .catch((err) => {
        if (isMounted) {
          setError(err?.response?.data?.message || err?.message || 'Unable to load accounts.');
        }
      })
      .finally(() => {
        if (isMounted) setLoading(false);
      });

    return () => {
      isMounted = false;
    };
  }, []);

  return (
    <Box sx={{ maxWidth: 1100, mx: 'auto' }}>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 3 }}>
        <Box>
          <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
            My Accounts
          </Typography>
          <Typography variant="body2" color="text.secondary">
            Bank accounts assigned to your customer profile
          </Typography>
        </Box>
        <Tooltip title="Refresh accounts">
          <span>
            <IconButton onClick={loadAccounts} disabled={loading} aria-label="Refresh accounts">
              <RefreshIcon />
            </IconButton>
          </span>
        </Tooltip>
      </Box>

      {error && (
        <Alert
          severity="error"
          sx={{ mb: 3 }}
          role="alert"
          action={
            <Button color="inherit" size="small" onClick={loadAccounts}>
              Retry
            </Button>
          }
        >
          {error}
        </Alert>
      )}

      <Card>
        <CardContent sx={{ p: 3 }}>
          {loading ? (
            <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', py: 6, gap: 2 }}>
              <CircularProgress color="primary" />
              <Typography variant="body2" color="text.secondary">
                Loading your bank accounts...
              </Typography>
            </Box>
          ) : accounts.length === 0 ? (
            <Box sx={{ textAlign: 'center', py: 5, px: 2 }}>
              <AccountBalanceIcon sx={{ fontSize: 52, color: 'text.disabled', mb: 1.5 }} />
              <Typography variant="h6" sx={{ fontWeight: 600, mb: 1 }}>
                No bank accounts available
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 520, mx: 'auto', mb: 3 }}>
                No bank account has been assigned to your profile yet. Your accounts will appear here automatically once the bank administrator creates and assigns an account to you.
              </Typography>
              <Button variant="outlined" startIcon={<ArrowBackIcon />} onClick={() => navigate('/customer/dashboard')}>
                Back to Dashboard
              </Button>
            </Box>
          ) : (
            <>
              <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 2 }}>
                <Typography variant="h6" sx={{ fontWeight: 600 }}>
                  Assigned Accounts ({accounts.length})
                </Typography>
                <Chip label="Verified" size="small" color="primary" variant="outlined" />
              </Box>
              <Divider sx={{ mb: 2.5 }} />
              <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' }, gap: 2 }}>
                {accounts.map((acc) => (
                  <Paper key={acc.id} variant="outlined" sx={{ p: 2.5, borderRadius: 2, bgcolor: '#f8fafc' }}>
                    <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 1 }}>
                      <Typography variant="subtitle1" sx={{ fontWeight: 600 }}>
                        {acc.accountType}
                      </Typography>
                      <Chip
                        label={acc.status}
                        size="small"
                        color={acc.status === 'ACTIVE' ? 'success' : 'default'}
                      />
                    </Box>
                    <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5, letterSpacing: 1 }}>
                      {maskAccountNumber(acc.accountNumber)}
                    </Typography>
                    <Typography variant="h5" sx={{ fontWeight: 700, mb: 2 }}>
                      {formatMoney(acc.balance, acc.currency)}
                    </Typography>
                    <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap' }}>
                      <Button
                        size="small"
                        variant="outlined"
                        startIcon={<VisibilityIcon />}
                        onClick={() => {
                          setSelectedAccountId(acc.id);
                          setDetailsOpen(true);
                        }}
                      >
                        Details
                      </Button>
                      <Button
                        size="small"
                        variant="outlined"
                        startIcon={<ReceiptLongIcon />}
                        onClick={() => navigate(`/customer/transactions?accountId=${acc.id}`)}
                      >
                        Transactions
                      </Button>
                      <Button
                        size="small"
                        variant="contained"
                        color="primary"
                        startIcon={<ArrowDownwardIcon />}
                        disabled={acc.status !== 'ACTIVE'}
                        onClick={() =>
                          setOpDialog({ open: true, mode: 'deposit', accountId: String(acc.id) })
                        }
                      >
                        Deposit
                      </Button>
                      <Button
                        size="small"
                        variant="outlined"
                        color="secondary"
                        startIcon={<ArrowUpwardIcon />}
                        disabled={acc.status !== 'ACTIVE'}
                        onClick={() =>
                          setOpDialog({ open: true, mode: 'withdraw', accountId: String(acc.id) })
                        }
                      >
                        Withdraw
                      </Button>
                    </Box>
                  </Paper>
                ))}
              </Box>
            </>
          )}
        </CardContent>
      </Card>

      <CustomerAccountDetailsDialog
        open={detailsOpen}
        accountId={selectedAccountId}
        onClose={() => setDetailsOpen(false)}
        onViewTransactions={(accId) => {
          setDetailsOpen(false);
          navigate(`/customer/transactions?accountId=${accId}`);
        }}
      />

      {opDialog.open && (
        <AccountOperationDialog
          open={opDialog.open}
          mode={opDialog.mode}
          accounts={accounts}
          initialAccountId={opDialog.accountId}
          onClose={() => setOpDialog((p) => ({ ...p, open: false }))}
          onSuccess={async (txResult) => {
            setSuccessMessage(
              `${txResult.transactionType} succeeded (Ref: ${txResult.transactionReference}, Status: ${txResult.status}).`
            );
            await loadAccounts();
          }}
        />
      )}

      <Snackbar
        open={Boolean(successMessage)}
        autoHideDuration={5000}
        onClose={() => setSuccessMessage('')}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'right' }}
      >
        <Alert
          onClose={() => setSuccessMessage('')}
          severity="success"
          variant="filled"
          sx={{ width: '100%' }}
        >
          {successMessage}
        </Alert>
      </Snackbar>
    </Box>
  );
}
