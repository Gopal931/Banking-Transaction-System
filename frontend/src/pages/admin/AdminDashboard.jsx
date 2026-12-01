import { useEffect, useState } from 'react';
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
  Divider,
  Button,
  TextField,
  CircularProgress,
  IconButton,
  Tooltip,
} from '@mui/material';
import { useNavigate } from 'react-router-dom';
import PeopleIcon from '@mui/icons-material/People';
import AccountBalanceWalletIcon from '@mui/icons-material/AccountBalanceWallet';
import AccountBalanceIcon from '@mui/icons-material/AccountBalance';
import TrendingUpIcon from '@mui/icons-material/TrendingUp';
import ArrowDownwardIcon from '@mui/icons-material/ArrowDownward';
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward';
import SwapHorizIcon from '@mui/icons-material/SwapHoriz';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import WarningAmberIcon from '@mui/icons-material/WarningAmber';
import ReplayIcon from '@mui/icons-material/Replay';
import RefreshIcon from '@mui/icons-material/Refresh';
import VisibilityIcon from '@mui/icons-material/Visibility';
import StatCard from '../../components/StatCard';
import {
  TransactionTrendChart,
  GrowthTrendChart,
  DistributionBreakdownCard,
} from '../../components/admin/DashboardCharts';
import AdminTransactionDetailsDialog from '../../components/admin/AdminTransactionDetailsDialog';
import {
  getAdminDashboardAnalytics,
  searchAdminTransactions,
} from '../../services/api';
import { useAuth } from '../../hooks';

function formatMoney(amount, currency = 'USD') {
  const numeric = Number(amount ?? 0);
  if (Number.isNaN(numeric)) return `${currency} 0.00`;
  try {
    return new Intl.NumberFormat('en-US', { style: 'currency', currency }).format(numeric);
  } catch {
    return `${currency} ${numeric.toFixed(2)}`;
  }
}

function toIsoDate(date) {
  return date.toISOString().slice(0, 10);
}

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

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString();
}

export default function AdminDashboard() {
  const { user } = useAuth();
  const navigate = useNavigate();

  const [startDateInput, setStartDateInput] = useState('');
  const [endDateInput, setEndDateInput] = useState('');
  const [appliedDates, setAppliedDates] = useState({ startDate: '', endDate: '' });
  const [dateError, setDateError] = useState('');

  const [analytics, setAnalytics] = useState(null);
  const [recentTransactions, setRecentTransactions] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [refreshTick, setRefreshTick] = useState(0);

  const [detailsOpen, setDetailsOpen] = useState(false);
  const [selectedTx, setSelectedTx] = useState(null);

  useEffect(() => {
    let cancelled = false;
    Promise.all([
      getAdminDashboardAnalytics(appliedDates),
      searchAdminTransactions({ page: 0, size: 5, sortBy: 'createdAt', sortDir: 'desc' }),
    ])
      .then(([analyticsData, recentData]) => {
        if (!cancelled) {
          setAnalytics(analyticsData);
          setRecentTransactions(Array.isArray(recentData?.content) ? recentData.content : []);
          setError('');
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(
            err?.response?.data?.message ||
              err?.message ||
              'Failed to load dashboard analytics.'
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
  }, [appliedDates, refreshTick]);

  const handleRefresh = () => {
    setLoading(true);
    setError('');
    setRefreshTick((prev) => prev + 1);
  };

  const handleApplyDateFilter = (event) => {
    event?.preventDefault();
    if (startDateInput && endDateInput && startDateInput > endDateInput) {
      setDateError('Start date cannot be after end date.');
      return;
    }
    setDateError('');
    setLoading(true);
    setAppliedDates({ startDate: startDateInput, endDate: endDateInput });
  };

  const handlePreset = (days) => {
    setDateError('');
    setLoading(true);
    if (!days) {
      setStartDateInput('');
      setEndDateInput('');
      setAppliedDates({ startDate: '', endDate: '' });
      return;
    }
    const end = new Date();
    const start = new Date();
    start.setUTCDate(end.getUTCDate() - (days - 1));
    const startStr = toIsoDate(start);
    const endStr = toIsoDate(end);
    setStartDateInput(startStr);
    setEndDateInput(endStr);
    setAppliedDates({ startDate: startStr, endDate: endStr });
  };

  const summary = analytics?.summary || {};
  const isFiltered = Boolean(appliedDates.startDate || appliedDates.endDate);
  const flowPeriodLabel = isFiltered
    ? `${appliedDates.startDate || 'Start'} to ${appliedDates.endDate || 'Today'}`
    : 'All Time (Successful)';

  return (
    <Box sx={{ maxWidth: 1280, mx: 'auto' }}>
      <Alert severity="success" sx={{ mb: 3 }}>
        Authenticated as <strong>{user?.email || 'Administrator'}</strong> (Role:{' '}
        <strong>{user?.role || 'ADMIN'}</strong>). Live PostgreSQL analytics enabled.
      </Alert>

      {/* Header & Date Filter Bar */}
      <Box
        sx={{
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: { xs: 'flex-start', md: 'center' },
          flexDirection: { xs: 'column', md: 'row' },
          gap: 2,
          mb: 3,
        }}
      >
        <Box>
          <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
            Admin Dashboard
          </Typography>
          <Typography variant="body2" color="text.secondary">
            Real-time snapshots of customers and bank-held balances alongside transaction flow analytics
          </Typography>
        </Box>

        <Button
          variant="outlined"
          startIcon={<RefreshIcon />}
          onClick={handleRefresh}
          disabled={loading}
        >
          Refresh
        </Button>
      </Box>

      {/* Date Range Controls */}
      <Card sx={{ mb: 3 }}>
        <CardContent sx={{ py: 2 }}>
          <Box
            component="form"
            onSubmit={handleApplyDateFilter}
            sx={{
              display: 'flex',
              flexWrap: 'wrap',
              gap: 1.5,
              alignItems: 'center',
              justifyContent: 'space-between',
            }}
          >
            <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1, alignItems: 'center' }}>
              <Button size="small" variant={!isFiltered ? 'contained' : 'outlined'} onClick={() => handlePreset(0)}>
                All Time
              </Button>
              <Button size="small" variant="outlined" onClick={() => handlePreset(7)}>
                Last 7 Days
              </Button>
              <Button size="small" variant="outlined" onClick={() => handlePreset(30)}>
                Last 30 Days
              </Button>
            </Box>

            <Box sx={{ display: 'flex', flexWrap: 'wrap', gap: 1.5, alignItems: 'center' }}>
              <TextField
                size="small"
                type="date"
                label="Start Date"
                value={startDateInput}
                onChange={(e) => setStartDateInput(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <TextField
                size="small"
                type="date"
                label="End Date"
                value={endDateInput}
                onChange={(e) => setEndDateInput(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <Button type="submit" variant="contained" size="medium" disabled={loading}>
                Apply
              </Button>
            </Box>
          </Box>
          {dateError && (
            <Alert severity="warning" sx={{ mt: 1.5 }}>
              {dateError}
            </Alert>
          )}
        </CardContent>
      </Card>

      {error && (
        <Alert
          severity="error"
          sx={{ mb: 3 }}
          action={
            <Button color="inherit" size="small" onClick={handleRefresh} disabled={loading}>
              Retry
            </Button>
          }
        >
          {error}
        </Alert>
      )}

      {loading && !analytics ? (
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 8 }}>
          <CircularProgress />
        </Box>
      ) : (
        <>
          {/* Section 1: Current Database Snapshot */}
          <Typography variant="subtitle2" color="text.secondary" sx={{ mb: 1.5, fontWeight: 700, textTransform: 'uppercase' }}>
            Current Institution Snapshot (Account Balances & Entities)
          </Typography>
          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, 1fr)' },
              gap: 2.5,
              mb: 4,
            }}
          >
            <StatCard
              title="Total Customers"
              value={Number(summary.totalCustomers ?? 0).toLocaleString()}
              subtitle="Current registered customers"
              icon={<PeopleIcon />}
              color="#0f3a68"
            />
            <StatCard
              title="Total Bank Accounts"
              value={Number(summary.totalAccounts ?? 0).toLocaleString()}
              subtitle="Across all types & statuses"
              icon={<AccountBalanceWalletIcon />}
              color="#00838f"
            />
            <StatCard
              title="Total Bank-Held Balance"
              value={formatMoney(summary.totalBankBalance)}
              subtitle="Current sum of account balances"
              icon={<AccountBalanceIcon />}
              color="#1b5e20"
            />
          </Box>

          {/* Section 2: Transaction Flow Volume & Operational Counts */}
          <Typography variant="subtitle2" color="text.secondary" sx={{ mb: 1.5, fontWeight: 700, textTransform: 'uppercase' }}>
            Transaction Flow Volume & Outcomes ({flowPeriodLabel})
          </Typography>
          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', sm: 'repeat(2, 1fr)', lg: 'repeat(4, 1fr)' },
              gap: 2.5,
              mb: 2.5,
            }}
          >
            <StatCard
              title="Overall Txn Volume"
              value={formatMoney(summary.overallTransactionVolume)}
              subtitle="Successful flow volume (not balance)"
              icon={<TrendingUpIcon />}
              color="#1976d2"
            />
            <StatCard
              title="Total Deposits"
              value={formatMoney(summary.totalDepositsAmount)}
              subtitle="Successful deposit volume"
              icon={<ArrowDownwardIcon />}
              color="#2e7d32"
            />
            <StatCard
              title="Total Withdrawals"
              value={formatMoney(summary.totalWithdrawalsAmount)}
              subtitle="Successful withdrawal volume"
              icon={<ArrowUpwardIcon />}
              color="#ed6c02"
            />
            <StatCard
              title="Total Transfer Volume"
              value={formatMoney(summary.totalTransferVolume)}
              subtitle="Successful transfer volume"
              icon={<SwapHorizIcon />}
              color="#0288d1"
            />
          </Box>

          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, 1fr)' },
              gap: 2.5,
              mb: 4,
            }}
          >
            <StatCard
              title="Successful Transactions"
              value={Number(summary.totalSuccessfulTransactions ?? 0).toLocaleString()}
              subtitle="Status: SUCCESS"
              icon={<CheckCircleIcon />}
              color="#2e7d32"
            />
            <StatCard
              title="Failed Operations"
              value={Number(summary.totalFailedTransactions ?? 0).toLocaleString()}
              subtitle="Deduplicated failed_transaction + FAILED"
              icon={<WarningAmberIcon />}
              color="#d32f2f"
            />
            <StatCard
              title="Reversed Transactions"
              value={Number(summary.totalReversedTransactions ?? 0).toLocaleString()}
              subtitle="Status: REVERSED"
              icon={<ReplayIcon />}
              color="#6a1b9a"
            />
          </Box>

          {/* Section 3: Charts */}
          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', lg: 'repeat(2, 1fr)' },
              gap: 3,
              mb: 3,
            }}
          >
            <TransactionTrendChart
              trends={analytics?.transactionTrends || []}
              startDate={analytics?.trendStartDate}
              endDate={analytics?.trendEndDate}
            />
            <GrowthTrendChart
              trends={analytics?.growthTrends || []}
              startDate={analytics?.trendStartDate}
              endDate={analytics?.trendEndDate}
            />
          </Box>

          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', md: 'repeat(2, 1fr)' },
              gap: 3,
              mb: 4,
            }}
          >
            <DistributionBreakdownCard
              title="Accounts by Type"
              subtitle="Current snapshot of accounts and balances by product type"
              items={analytics?.accountsByType || []}
              mode="type"
            />
            <DistributionBreakdownCard
              title="Accounts by Status"
              subtitle="Current snapshot of accounts and balances by lifecycle status"
              items={analytics?.accountsByStatus || []}
              mode="status"
            />
          </Box>

          {/* Section 4: Recent Transactions */}
          <Card>
            <CardContent sx={{ p: 3 }}>
              <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 2, flexWrap: 'wrap', gap: 1 }}>
                <Box>
                  <Typography variant="h6" sx={{ fontWeight: 600 }}>
                    Recent Transactions
                  </Typography>
                  <Typography variant="caption" color="text.secondary">
                    Latest 5 transactions across all customers and accounts
                  </Typography>
                </Box>
                <Button size="small" variant="outlined" onClick={() => navigate('/admin/transactions')}>
                  View All Transactions
                </Button>
              </Box>
              <Divider sx={{ mb: 2 }} />

              <TableContainer>
                <Table size="small">
                  <TableHead>
                    <TableRow sx={{ '& th': { fontWeight: 600, color: 'text.secondary' } }}>
                      <TableCell>Reference</TableCell>
                      <TableCell>Type</TableCell>
                      <TableCell>Status</TableCell>
                      <TableCell>Source</TableCell>
                      <TableCell>Destination</TableCell>
                      <TableCell align="right">Amount</TableCell>
                      <TableCell>Timestamp</TableCell>
                      <TableCell align="right">Details</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {recentTransactions.length === 0 ? (
                      <TableRow>
                        <TableCell colSpan={8} align="center" sx={{ py: 4 }}>
                          <Typography variant="body2" color="text.secondary">
                            No transactions recorded yet.
                          </Typography>
                        </TableCell>
                      </TableRow>
                    ) : (
                      recentTransactions.map((tx) => (
                        <TableRow key={tx.id} hover>
                          <TableCell sx={{ fontFamily: 'monospace', fontWeight: 600 }}>
                            {tx.transactionReference}
                          </TableCell>
                          <TableCell>
                            <Chip
                              label={tx.transactionType}
                              size="small"
                              color={getTypeColor(tx.transactionType)}
                              variant="outlined"
                            />
                          </TableCell>
                          <TableCell>
                            <Chip
                              label={tx.status}
                              size="small"
                              color={getStatusColor(tx.status)}
                            />
                          </TableCell>
                          <TableCell>
                            {tx.sourceAccountNumber || (tx.sourceAccountId ? `#${tx.sourceAccountId}` : '—')}
                          </TableCell>
                          <TableCell>
                            {tx.targetAccountNumber || (tx.targetAccountId ? `#${tx.targetAccountId}` : '—')}
                          </TableCell>
                          <TableCell align="right" sx={{ fontWeight: 600 }}>
                            {formatMoney(tx.amount, tx.currency)}
                          </TableCell>
                          <TableCell>{formatDateTime(tx.createdAt)}</TableCell>
                          <TableCell align="right">
                            <Tooltip title="View details">
                              <IconButton
                                size="small"
                                color="primary"
                                onClick={() => {
                                  setSelectedTx(tx);
                                  setDetailsOpen(true);
                                }}
                                aria-label={`Inspect ${tx.transactionReference}`}
                              >
                                <VisibilityIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                          </TableCell>
                        </TableRow>
                      ))
                    )}
                  </TableBody>
                </Table>
              </TableContainer>
            </CardContent>
          </Card>

          <AdminTransactionDetailsDialog
            open={detailsOpen}
            transaction={selectedTx}
            onClose={() => setDetailsOpen(false)}
          />
        </>
      )}
    </Box>
  );
}
