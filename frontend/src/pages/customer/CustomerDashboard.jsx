import { useState, useEffect, useCallback } from 'react';
import {
  Box,
  Typography,
  Card,
  CardContent,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Chip,
  Alert,
  Paper,
  Divider,
  Button,
  CircularProgress,
  IconButton,
  Tooltip,
  Snackbar,
} from '@mui/material';
import { useNavigate } from 'react-router-dom';
import AccountBalanceWalletIcon from '@mui/icons-material/AccountBalanceWallet';
import AccountBalanceIcon from '@mui/icons-material/AccountBalance';
import VerifiedUserIcon from '@mui/icons-material/VerifiedUser';
import RefreshIcon from '@mui/icons-material/Refresh';
import SwapHorizIcon from '@mui/icons-material/SwapHoriz';
import ArrowDownwardIcon from '@mui/icons-material/ArrowDownward';
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLong';
import StatCard from '../../components/StatCard';
import AccountOperationDialog from '../../components/customer/AccountOperationDialog';
import { useAuth } from '../../hooks';
import { getMyAccounts, getAccountTransactions } from '../../services/api';

function maskAccountNumber(accountNumber) {
  if (!accountNumber) return '••••';
  const str = String(accountNumber);
  if (str.length <= 4) return str;
  return `•••• ${str.slice(-4)}`;
}

function formatMoney(amount, currency = 'USD') {
  const numeric = Number(amount ?? 0);
  if (Number.isNaN(numeric)) return `${currency} 0.00`;
  try {
    return new Intl.NumberFormat('en-US', {
      style: 'currency',
      currency,
    }).format(numeric);
  } catch {
    return `${currency} ${numeric.toFixed(2)}`;
  }
}

function formatDate(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleDateString();
}

export default function CustomerDashboard() {
  const navigate = useNavigate();
  const { user, refreshUser } = useAuth();

  const [accounts, setAccounts] = useState([]);
  const [transactions, setTransactions] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [opDialog, setOpDialog] = useState({ open: false, mode: 'deposit' });
  const [successMessage, setSuccessMessage] = useState('');

  const loadDashboardData = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const accountList = await getMyAccounts();
      const safeAccounts = Array.isArray(accountList) ? accountList : [];
      setAccounts(safeAccounts);

      if (safeAccounts.length > 0 && safeAccounts[0]?.id) {
        const txPage = await getAccountTransactions(safeAccounts[0].id, { page: 0, size: 5 });
        setTransactions(Array.isArray(txPage?.content) ? txPage.content : []);
      } else {
        setTransactions([]);
      }
    } catch (err) {
      setError(
        err?.response?.data?.message ||
          err?.message ||
          'Unable to load your banking dashboard.'
      );
      setAccounts([]);
      setTransactions([]);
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
      .then(async (accountList) => {
        if (!isMounted) return;
        const safeAccounts = Array.isArray(accountList) ? accountList : [];
        setAccounts(safeAccounts);

        if (safeAccounts.length > 0 && safeAccounts[0]?.id) {
          const txPage = await getAccountTransactions(safeAccounts[0].id, { page: 0, size: 5 });
          if (isMounted) {
            setTransactions(Array.isArray(txPage?.content) ? txPage.content : []);
          }
        } else {
          setTransactions([]);
        }
      })
      .catch((err) => {
        if (isMounted) {
          setError(
            err?.response?.data?.message ||
              err?.message ||
              'Unable to load your banking dashboard.'
          );
          setAccounts([]);
          setTransactions([]);
        }
      })
      .finally(() => {
        if (isMounted) {
          setLoading(false);
        }
      });

    return () => {
      isMounted = false;
    };
  }, []);

  const handleRefresh = async () => {
    await refreshUser();
    await loadDashboardData();
  };

  const fullName = user
    ? `${user.firstName || ''} ${user.lastName || ''}`.trim() || user.email
    : 'Customer';

  const hasAccounts = accounts.length > 0;
  const activeAccounts = accounts.filter((acc) => acc.status === 'ACTIVE');
  const hasActiveAccount = activeAccounts.length > 0;

  const uniqueCurrencies = [...new Set(accounts.map((acc) => acc.currency || 'USD'))];
  const totalBalanceDisplay = !hasAccounts
    ? 'Unavailable'
    : uniqueCurrencies.length === 1
      ? formatMoney(
          accounts.reduce((sum, acc) => sum + Number(acc.balance ?? 0), 0),
          uniqueCurrencies[0]
        )
      : `${accounts.length} Currencies`;

  const accountStatusDisplay = !hasAccounts
    ? 'No Bank Account Assigned'
    : hasActiveAccount
      ? `${activeAccounts.length} Active`
      : accounts[0]?.status || 'Inactive';

  return (
    <Box sx={{ maxWidth: 1200, mx: 'auto' }}>
      {/* A. Welcome Section */}
      <Box
        sx={{
          display: 'flex',
          flexWrap: 'wrap',
          justifyContent: 'space-between',
          alignItems: 'flex-start',
          gap: 2,
          mb: 3,
        }}
      >
        <Box>
          <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
            Welcome, {fullName}
          </Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
            {user?.email ? `${user.email}` : ''}
            {user?.customerId ? ` • Customer ID: #${user.customerId}` : ''}
          </Typography>
        </Box>
        <Tooltip title="Refresh dashboard">
          <span>
            <IconButton onClick={handleRefresh} disabled={loading} aria-label="Refresh dashboard">
              <RefreshIcon />
            </IconButton>
          </span>
        </Tooltip>
      </Box>

      {error && (
        <Alert severity="error" sx={{ mb: 3 }} role="alert">
          {error}
        </Alert>
      )}

      {/* C. Account Assignment Information */}
      {!loading && !error && !hasAccounts && (
        <Alert severity="info" sx={{ mb: 3 }}>
          No bank account has been assigned to your profile yet. Your banking services will become available once the bank administrator creates and assigns an account to you.
        </Alert>
      )}

      {loading ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', py: 8, gap: 2 }}>
          <CircularProgress color="primary" />
          <Typography variant="body2" color="text.secondary">
            Loading your banking overview...
          </Typography>
        </Box>
      ) : (
        <>
          {/* B. Account Overview */}
          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', sm: 'repeat(2, 1fr)', md: 'repeat(3, 1fr)' },
              gap: 2.5,
              mb: 4,
            }}
          >
            <StatCard
              title="Total Bank Accounts"
              value={String(accounts.length)}
              subtitle={hasAccounts ? 'Assigned to your profile' : 'Awaiting account assignment'}
              icon={<AccountBalanceIcon />}
              color="#00838f"
            />
            <StatCard
              title="Account Balance"
              value={totalBalanceDisplay}
              subtitle={
                hasAccounts
                  ? uniqueCurrencies.length === 1
                    ? 'Combined balance across your accounts'
                    : 'View individual account balances below'
                  : 'No active account assigned'
              }
              icon={<AccountBalanceWalletIcon />}
              color="#0f3a68"
            />
            <StatCard
              title="Account Status"
              value={accountStatusDisplay}
              subtitle={
                hasAccounts
                  ? 'Current banking account status'
                  : 'Administrator will assign your account'
              }
              icon={<VerifiedUserIcon />}
              color={hasActiveAccount ? '#2e7d32' : '#ed6c02'}
            />
          </Box>

          {/* F. Banking Actions */}
          <Card sx={{ mb: 4 }}>
            <CardContent sx={{ p: 3 }}>
              <Box sx={{ display: 'flex', flexWrap: 'wrap', justifyContent: 'space-between', alignItems: 'center', gap: 2, mb: 2 }}>
                <Box>
                  <Typography variant="h6" sx={{ fontWeight: 600 }}>
                    Banking Actions
                  </Typography>
                  <Typography variant="caption" color="text.secondary">
                    {hasActiveAccount
                      ? 'Quick access to account operations'
                      : 'Deposit, Withdraw, and Transfer actions are unavailable until an active bank account is assigned to your profile.'}
                  </Typography>
                </Box>
              </Box>
              <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1.5 }}>
                <Button
                  variant="contained"
                  color="primary"
                  startIcon={<ArrowDownwardIcon />}
                  disabled={!hasActiveAccount}
                  onClick={() => setOpDialog({ open: true, mode: 'deposit' })}
                >
                  Deposit
                </Button>
                <Button
                  variant="outlined"
                  color="primary"
                  startIcon={<ArrowUpwardIcon />}
                  disabled={!hasActiveAccount}
                  onClick={() => setOpDialog({ open: true, mode: 'withdraw' })}
                >
                  Withdraw
                </Button>
                <Button
                  variant="outlined"
                  color="secondary"
                  startIcon={<SwapHorizIcon />}
                  disabled={!hasActiveAccount}
                  onClick={() => navigate('/customer/transfer')}
                >
                  Transfer
                </Button>
              </Box>
            </CardContent>
          </Card>

          {/* D. My Accounts Section */}
          <Card sx={{ mb: 4 }}>
            <CardContent sx={{ p: 3 }}>
              <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 2 }}>
                <Typography variant="h6" sx={{ fontWeight: 600 }}>
                  My Accounts
                </Typography>
                <Chip
                  label={`${accounts.length} ${accounts.length === 1 ? 'Account' : 'Accounts'}`}
                  size="small"
                  variant="outlined"
                />
              </Box>
              <Divider sx={{ mb: 2.5 }} />

              {!hasAccounts ? (
                <Box sx={{ textAlign: 'center', py: 4, px: 2 }}>
                  <AccountBalanceIcon sx={{ fontSize: 48, color: 'text.disabled', mb: 1.5 }} />
                  <Typography variant="subtitle1" sx={{ fontWeight: 600, mb: 0.5 }}>
                    No bank accounts available
                  </Typography>
                  <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 480, mx: 'auto' }}>
                    An administrator has not assigned a bank account to your profile yet. Once assigned, your accounts and balances will appear here automatically.
                  </Typography>
                </Box>
              ) : (
                <Box
                  sx={{
                    display: 'grid',
                    gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' },
                    gap: 2,
                  }}
                >
                  {accounts.map((acc) => (
                    <Paper
                      key={acc.id}
                      variant="outlined"
                      sx={{ p: 2.5, borderRadius: 2, bgcolor: '#f8fafc' }}
                    >
                      <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', mb: 1 }}>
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
                      <Typography variant="h5" sx={{ fontWeight: 700, color: 'text.primary' }}>
                        {formatMoney(acc.balance, acc.currency)}
                      </Typography>
                    </Paper>
                  ))}
                </Box>
              )}
            </CardContent>
          </Card>

          {/* E. Recent Transactions */}
          <Card>
            <CardContent sx={{ p: 3 }}>
              <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 2 }}>
                <Typography variant="h6" sx={{ fontWeight: 600 }}>
                  Recent Transactions
                </Typography>
                {hasAccounts && (
                  <Button size="small" onClick={() => navigate('/customer/transactions')}>
                    View All
                  </Button>
                )}
              </Box>
              <Divider sx={{ mb: 2 }} />

              {!hasAccounts || transactions.length === 0 ? (
                <Box sx={{ textAlign: 'center', py: 4, px: 2 }}>
                  <ReceiptLongIcon sx={{ fontSize: 44, color: 'text.disabled', mb: 1.5 }} />
                  <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 520, mx: 'auto' }}>
                    {!hasAccounts
                      ? 'Your transactions will appear here once your bank account is assigned and you start using banking services.'
                      : 'No transactions have been recorded for your primary account yet.'}
                  </Typography>
                </Box>
              ) : (
                <TableContainer>
                  <Table size="medium">
                    <TableHead>
                      <TableRow sx={{ '& th': { fontWeight: 600, color: 'text.secondary' } }}>
                        <TableCell>Date</TableCell>
                        <TableCell>Reference</TableCell>
                        <TableCell>Description</TableCell>
                        <TableCell>Type</TableCell>
                        <TableCell align="right">Amount</TableCell>
                        <TableCell align="center">Status</TableCell>
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {transactions.map((txn) => (
                        <TableRow key={txn.id} hover>
                          <TableCell sx={{ fontSize: '0.875rem' }}>
                            {formatDate(txn.createdAt)}
                          </TableCell>
                          <TableCell sx={{ fontSize: '0.8rem', color: 'text.secondary' }}>
                            {txn.transactionReference}
                          </TableCell>
                          <TableCell sx={{ fontWeight: 500 }}>
                            {txn.description || txn.transactionType}
                          </TableCell>
                          <TableCell>
                            <Chip label={txn.transactionType} size="small" variant="outlined" />
                          </TableCell>
                          <TableCell align="right" sx={{ fontWeight: 600 }}>
                            {formatMoney(txn.amount, txn.currency)}
                          </TableCell>
                          <TableCell align="center">
                            <Chip
                              label={txn.status}
                              size="small"
                              color={txn.status === 'SUCCESS' ? 'success' : 'default'}
                              sx={{ height: 22 }}
                            />
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TableContainer>
              )}
            </CardContent>
          </Card>
        </>
      )}

      {opDialog.open && (
        <AccountOperationDialog
          open={opDialog.open}
          mode={opDialog.mode}
          accounts={accounts}
          onClose={() => setOpDialog((p) => ({ ...p, open: false }))}
          onSuccess={async (txResult) => {
            setSuccessMessage(
              `${txResult.transactionType} succeeded (Ref: ${txResult.transactionReference}, Status: ${txResult.status}).`
            );
            await handleRefresh();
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
