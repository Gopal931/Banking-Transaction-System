import { useEffect, useState } from 'react';
import {
  Box,
  Typography,
  Card,
  CardContent,
  Tabs,
  Tab,
  TextField,
  MenuItem,
  Button,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Chip,
  Alert,
  CircularProgress,
  Divider,
} from '@mui/material';
import AssessmentIcon from '@mui/icons-material/Assessment';
import RefreshIcon from '@mui/icons-material/Refresh';
import {
  getTopAccountsReport,
  getFailedByReasonReport,
  getDailyByTypeReport,
  getHighActivityAccountsReport,
  getCustomerHistoryReport,
  searchCustomers,
} from '../../services/api';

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

function getStatusColor(status) {
  switch (status) {
    case 'SUCCESS':
    case 'ACTIVE':
      return 'success';
    case 'PENDING':
    case 'FROZEN':
      return 'warning';
    case 'FAILED':
    case 'CLOSED':
      return 'error';
    case 'REVERSED':
    case 'DORMANT':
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

export default function AdminReportsPage() {
  const [activeTab, setActiveTab] = useState(0);

  // Report 3 (Daily by Type) parameters
  const [dailyStartInput, setDailyStartInput] = useState('');
  const [dailyEndInput, setDailyEndInput] = useState('');
  const [dailyApplied, setDailyApplied] = useState({ startDate: '', endDate: '' });

  // Report 4 (High Activity Accounts) parameters
  const [minTxInput, setMinTxInput] = useState('5');
  const [minTxApplied, setMinTxApplied] = useState(5);

  // Report 5 (Customer History) parameters
  const [customers, setCustomers] = useState([]);
  const [customerIdInput, setCustomerIdInput] = useState('');
  const [custStartInput, setCustStartInput] = useState('');
  const [custEndInput, setCustEndInput] = useState('');
  const [custApplied, setCustApplied] = useState({ customerId: '', startDate: '', endDate: '' });

  const [validationError, setValidationError] = useState('');
  const [rows, setRows] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [refreshTick, setRefreshTick] = useState(0);

  // Load customer list for Report 5 selector only when tab 4 is first opened
  useEffect(() => {
    if (activeTab !== 4 || customers.length > 0) {
      return undefined;
    }
    let cancelled = false;
    searchCustomers({ page: 0, size: 50 })
      .then((data) => {
        if (!cancelled && Array.isArray(data?.content)) {
          setCustomers(data.content);
        }
      })
      .catch(() => {
        // Manual customerId input remains available if selector lookup fails
      });
    return () => {
      cancelled = true;
    };
  }, [activeTab, customers.length]);

  // Fetch data for the currently active tab only
  useEffect(() => {
    if (activeTab === 4 && !custApplied.customerId) {
      return undefined;
    }

    let cancelled = false;

    const executeRequest = async () => {
      switch (activeTab) {
        case 0:
          return getTopAccountsReport();
        case 1:
          return getFailedByReasonReport();
        case 2:
          return getDailyByTypeReport(dailyApplied);
        case 3:
          return getHighActivityAccountsReport({ minTransactions: minTxApplied });
        case 4:
          return getCustomerHistoryReport(custApplied.customerId, {
            startDate: custApplied.startDate,
            endDate: custApplied.endDate,
          });
        default:
          return [];
      }
    };

    executeRequest()
      .then((data) => {
        if (!cancelled) {
          setRows(Array.isArray(data) ? data : []);
          setError('');
        }
      })
      .catch((err) => {
        if (!cancelled) {
          const message =
            err?.response?.status === 404
              ? err?.response?.data?.message || 'Requested customer was not found.'
              : err?.response?.data?.message || 'Failed to load report data. Please try again.';
          setError(message);
          setRows([]);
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
  }, [activeTab, dailyApplied, minTxApplied, custApplied, refreshTick]);

  const handleTabChange = (_, newTab) => {
    setActiveTab(newTab);
    setValidationError('');
    setError('');
    setRows([]);
    setLoading(newTab !== 4 || Boolean(custApplied.customerId));
  };

  const handleRefresh = () => {
    if (activeTab === 4 && !custApplied.customerId) {
      return;
    }
    setError('');
    setLoading(true);
    setRefreshTick((prev) => prev + 1);
  };

  const handleDailySubmit = (event) => {
    event.preventDefault();
    if (dailyStartInput && dailyEndInput && dailyStartInput > dailyEndInput) {
      setValidationError('Start date cannot be after end date.');
      return;
    }
    setValidationError('');
    setError('');
    setLoading(true);
    setDailyApplied({ startDate: dailyStartInput, endDate: dailyEndInput });
    setRefreshTick((prev) => prev + 1);
  };

  const handleHighActivitySubmit = (event) => {
    event.preventDefault();
    const parsed = Number(minTxInput);
    if (minTxInput === '' || Number.isNaN(parsed) || !Number.isInteger(parsed) || parsed < 0) {
      setValidationError('Minimum transactions must be a whole number greater than or equal to 0.');
      return;
    }
    setValidationError('');
    setError('');
    setLoading(true);
    setMinTxApplied(parsed);
    setRefreshTick((prev) => prev + 1);
  };

  const handleCustomerHistorySubmit = (event) => {
    event.preventDefault();
    const parsedId = Number(customerIdInput);
    if (!customerIdInput || Number.isNaN(parsedId) || !Number.isInteger(parsedId) || parsedId <= 0) {
      setValidationError('Please select a customer or enter a valid positive Customer ID.');
      return;
    }
    if (custStartInput && custEndInput && custStartInput > custEndInput) {
      setValidationError('Start date cannot be after end date.');
      return;
    }
    setValidationError('');
    setError('');
    setLoading(true);
    setCustApplied({
      customerId: String(parsedId),
      startDate: custStartInput,
      endDate: custEndInput,
    });
    setRefreshTick((prev) => prev + 1);
  };

  const renderTableContent = () => {
    if (activeTab === 4 && !custApplied.customerId) {
      return (
        <Box sx={{ py: 5, textAlign: 'center' }}>
          <Typography variant="body1" sx={{ fontWeight: 600 }}>
            Select a customer to generate history
          </Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
            Choose a customer or enter a Customer ID above and click Load Report.
          </Typography>
        </Box>
      );
    }

    if (loading) {
      return (
        <Box sx={{ py: 6, textAlign: 'center' }}>
          <CircularProgress size={32} />
          <Typography variant="body2" color="text.secondary" sx={{ mt: 1.5 }}>
            Loading report data...
          </Typography>
        </Box>
      );
    }

    if (rows.length === 0) {
      return (
        <Box sx={{ py: 5, textAlign: 'center' }}>
          <Typography variant="body1" sx={{ fontWeight: 600 }}>
            No records found
          </Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
            No matching rows were returned for the selected report criteria.
          </Typography>
        </Box>
      );
    }

    if (activeTab === 0) {
      return (
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 700 }}>Account #</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Type</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Status</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Customer</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Txn Volume (Count)</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Total Amount</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {rows.map((r) => (
                <TableRow key={r.accountId} hover>
                  <TableCell sx={{ fontFamily: 'monospace', fontWeight: 600 }}>{r.accountNumber}</TableCell>
                  <TableCell>{r.accountType}</TableCell>
                  <TableCell>
                    <Chip label={r.accountStatus} size="small" color={getStatusColor(r.accountStatus)} />
                  </TableCell>
                  <TableCell>{r.customerName} (#{r.customerId})</TableCell>
                  <TableCell align="right" sx={{ fontWeight: 700 }}>{r.transactionVolumeCount}</TableCell>
                  <TableCell align="right" sx={{ fontWeight: 600 }}>{formatMoney(r.totalTransactionAmount)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      );
    }

    if (activeTab === 1) {
      return (
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 700 }}>Failure Reason</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Failure Count</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Total Attempted Amount</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Latest Failure</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {rows.map((r) => (
                <TableRow key={r.failureReason} hover>
                  <TableCell>
                    <Chip label={r.failureReason} size="small" color="error" variant="outlined" />
                  </TableCell>
                  <TableCell align="right" sx={{ fontWeight: 700 }}>{r.failureCount}</TableCell>
                  <TableCell align="right" sx={{ fontWeight: 600 }}>{formatMoney(r.totalAttemptedAmount)}</TableCell>
                  <TableCell>{formatDateTime(r.latestFailureAt)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      );
    }

    if (activeTab === 2) {
      return (
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 700 }}>Date (UTC)</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Transaction Type</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Transaction Count</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Total Amount</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {rows.map((r, idx) => (
                <TableRow key={`${r.transactionDate}-${r.transactionType}-${idx}`} hover>
                  <TableCell sx={{ fontFamily: 'monospace' }}>{r.transactionDate}</TableCell>
                  <TableCell>
                    <Chip label={r.transactionType} size="small" color={getTypeColor(r.transactionType)} variant="outlined" />
                  </TableCell>
                  <TableCell align="right" sx={{ fontWeight: 600 }}>{r.transactionCount}</TableCell>
                  <TableCell align="right" sx={{ fontWeight: 700 }}>{formatMoney(r.totalAmount)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      );
    }

    if (activeTab === 3) {
      return (
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 700 }}>Account #</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Type</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Status</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Customer</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Balance</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Txn Count</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">Total Volume Amount</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {rows.map((r) => (
                <TableRow key={r.accountId} hover>
                  <TableCell sx={{ fontFamily: 'monospace', fontWeight: 600 }}>{r.accountNumber}</TableCell>
                  <TableCell>{r.accountType}</TableCell>
                  <TableCell>
                    <Chip label={r.accountStatus} size="small" color={getStatusColor(r.accountStatus)} />
                  </TableCell>
                  <TableCell>{r.customerName} (#{r.customerId})</TableCell>
                  <TableCell align="right">{formatMoney(r.balance, r.currency)}</TableCell>
                  <TableCell align="right" sx={{ fontWeight: 700 }}>{r.transactionCount}</TableCell>
                  <TableCell align="right" sx={{ fontWeight: 600 }}>{formatMoney(r.totalTransactionAmount, r.currency)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      );
    }

    return (
      <TableContainer>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell sx={{ fontWeight: 700 }}>Reference</TableCell>
              <TableCell sx={{ fontWeight: 700 }}>Type</TableCell>
              <TableCell sx={{ fontWeight: 700 }}>Status</TableCell>
              <TableCell sx={{ fontWeight: 700 }}>Source Account</TableCell>
              <TableCell sx={{ fontWeight: 700 }}>Target Account</TableCell>
              <TableCell sx={{ fontWeight: 700 }} align="right">Amount</TableCell>
              <TableCell sx={{ fontWeight: 700 }}>Description</TableCell>
              <TableCell sx={{ fontWeight: 700 }}>Timestamp</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((r) => (
              <TableRow key={r.transactionId} hover>
                <TableCell sx={{ fontFamily: 'monospace', fontWeight: 600 }}>{r.transactionReference}</TableCell>
                <TableCell>
                  <Chip label={r.transactionType} size="small" color={getTypeColor(r.transactionType)} variant="outlined" />
                </TableCell>
                <TableCell>
                  <Chip label={r.status} size="small" color={getStatusColor(r.status)} />
                </TableCell>
                <TableCell sx={{ fontFamily: 'monospace' }}>{r.sourceAccountNumber || '—'}</TableCell>
                <TableCell sx={{ fontFamily: 'monospace' }}>{r.targetAccountNumber || '—'}</TableCell>
                <TableCell align="right" sx={{ fontWeight: 700 }}>{formatMoney(r.amount, r.currency)}</TableCell>
                <TableCell>{r.description || '—'}</TableCell>
                <TableCell>{formatDateTime(r.createdAt)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    );
  };

  return (
    <Box sx={{ maxWidth: 1280, mx: 'auto' }}>
      <Box
        sx={{
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: { xs: 'flex-start', sm: 'center' },
          flexDirection: { xs: 'column', sm: 'row' },
          gap: 2,
          mb: 3,
        }}
      >
        <Box>
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
            <AssessmentIcon color="primary" />
            <Typography variant="h4" sx={{ fontWeight: 700 }}>
              Financial Reports & Auditing
            </Typography>
          </Box>
          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
            PostgreSQL-backed operational reports for account volume, failed operations, daily totals, and customer history.
          </Typography>
        </Box>

        <Button
          variant="outlined"
          startIcon={<RefreshIcon />}
          onClick={handleRefresh}
          disabled={loading || (activeTab === 4 && !custApplied.customerId)}
        >
          Refresh
        </Button>
      </Box>

      <Card sx={{ mb: 3 }}>
        <Tabs
          value={activeTab}
          onChange={handleTabChange}
          variant="scrollable"
          scrollButtons="auto"
          aria-label="Admin SQL report tabs"
        >
          <Tab label="Top 10 Accounts" />
          <Tab label="Failed by Reason" />
          <Tab label="Daily by Type" />
          <Tab label="High Activity Accounts" />
          <Tab label="Customer History" />
        </Tabs>
        <Divider />

        <CardContent>
          {activeTab === 2 && (
            <Box
              component="form"
              onSubmit={handleDailySubmit}
              sx={{ display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center', mb: 2 }}
            >
              <TextField
                size="small"
                type="date"
                label="Start Date"
                value={dailyStartInput}
                onChange={(e) => setDailyStartInput(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <TextField
                size="small"
                type="date"
                label="End Date"
                value={dailyEndInput}
                onChange={(e) => setDailyEndInput(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <Button type="submit" variant="contained" disabled={loading}>
                Load Report
              </Button>
            </Box>
          )}

          {activeTab === 3 && (
            <Box
              component="form"
              onSubmit={handleHighActivitySubmit}
              sx={{ display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center', mb: 2 }}
            >
              <TextField
                size="small"
                type="number"
                label="Minimum Transactions"
                value={minTxInput}
                onChange={(e) => setMinTxInput(e.target.value)}
                slotProps={{ htmlInput: { min: 0, step: 1 } }}
                sx={{ width: 220 }}
              />
              <Button type="submit" variant="contained" disabled={loading}>
                Load Report
              </Button>
            </Box>
          )}

          {activeTab === 4 && (
            <Box
              component="form"
              onSubmit={handleCustomerHistorySubmit}
              sx={{ display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center', mb: 2 }}
            >
              {customers.length > 0 && (
                <TextField
                  select
                  size="small"
                  label="Select Customer"
                  value={customers.some((c) => String(c.id) === String(customerIdInput)) ? String(customerIdInput) : ''}
                  onChange={(e) => setCustomerIdInput(e.target.value)}
                  sx={{ minWidth: 240 }}
                >
                  <MenuItem value="">— Custom Customer ID —</MenuItem>
                  {customers.map((c) => (
                    <MenuItem key={c.id} value={String(c.id)}>
                      #{c.id} — {c.firstName} {c.lastName} ({c.email})
                    </MenuItem>
                  ))}
                </TextField>
              )}
              <TextField
                size="small"
                type="number"
                label="Customer ID"
                value={customerIdInput}
                onChange={(e) => setCustomerIdInput(e.target.value)}
                slotProps={{ htmlInput: { min: 1, step: 1 } }}
                sx={{ width: 160 }}
              />
              <TextField
                size="small"
                type="date"
                label="Start Date"
                value={custStartInput}
                onChange={(e) => setCustStartInput(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <TextField
                size="small"
                type="date"
                label="End Date"
                value={custEndInput}
                onChange={(e) => setCustEndInput(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
              />
              <Button type="submit" variant="contained" disabled={loading}>
                Load Report
              </Button>
            </Box>
          )}

          {validationError && (
            <Alert severity="warning" sx={{ mb: 2 }}>
              {validationError}
            </Alert>
          )}

          {error && (
            <Alert
              severity="error"
              sx={{ mb: 2 }}
              action={
                <Button color="inherit" size="small" onClick={handleRefresh} disabled={loading}>
                  Retry
                </Button>
              }
            >
              {error}
            </Alert>
          )}

          {renderTableContent()}
        </CardContent>
      </Card>
    </Box>
  );
}
