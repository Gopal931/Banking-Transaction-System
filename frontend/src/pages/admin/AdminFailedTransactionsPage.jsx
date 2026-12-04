import { useState, useEffect, useCallback } from 'react';
import {
  Box,
  Typography,
  Card,
  CardContent,
  TextField,
  Button,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TablePagination,
  Chip,
  Alert,
  CircularProgress,
  IconButton,
  InputAdornment,
  Tooltip,
  MenuItem,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import ClearIcon from '@mui/icons-material/Clear';
import RefreshIcon from '@mui/icons-material/Refresh';
import WarningAmberIcon from '@mui/icons-material/WarningAmber';
import { getAdminFailedTransactions } from '../../services/api';

const TRANSACTION_TYPES = [
  { value: '', label: 'All Types' },
  { value: 'DEPOSIT', label: 'Deposit' },
  { value: 'WITHDRAWAL', label: 'Withdrawal' },
  { value: 'TRANSFER', label: 'Transfer' },
];

const ERROR_CODES = [
  { value: '', label: 'All Error Codes' },
  { value: 'INSUFFICIENT_FUNDS', label: 'Insufficient Funds' },
  { value: 'ACCOUNT_CONFLICT', label: 'Account Conflict' },
  { value: 'ACCOUNT_NOT_FOUND', label: 'Account Not Found' },
  { value: 'INVALID_REQUEST', label: 'Invalid Request' },
  { value: 'EXECUTOR_SATURATED', label: 'Executor Saturated' },
  { value: 'INTERNAL_ERROR', label: 'Internal Error' },
];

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

export default function AdminFailedTransactionsPage() {
  const [failedTxns, setFailedTxns] = useState([]);
  const [totalElements, setTotalElements] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [searchInput, setSearchInput] = useState('');
  const [typeInput, setTypeInput] = useState('');
  const [errorCodeInput, setErrorCodeInput] = useState('');

  const [appliedFilters, setAppliedFilters] = useState({
    search: '',
    transactionType: '',
    errorCode: '',
  });

  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(20);

  const loadFailedTransactions = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await getAdminFailedTransactions({
        search: appliedFilters.search,
        transactionType: appliedFilters.transactionType,
        errorCode: appliedFilters.errorCode,
        page,
        size: rowsPerPage,
      });
      setFailedTxns(Array.isArray(data?.content) ? data.content : []);
      setTotalElements(typeof data?.totalElements === 'number' ? data.totalElements : 0);
    } catch (err) {
      setError(
        err?.response?.data?.message || err?.message || 'Failed to load failed transactions.'
      );
      setFailedTxns([]);
      setTotalElements(0);
    } finally {
      setLoading(false);
    }
  }, [appliedFilters, page, rowsPerPage]);

  useEffect(() => {
    loadFailedTransactions();
  }, [loadFailedTransactions]);

  const handleApplyFilters = (e) => {
    e.preventDefault();
    setPage(0);
    setAppliedFilters({
      search: searchInput.trim(),
      transactionType: typeInput,
      errorCode: errorCodeInput,
    });
  };

  const handleClearFilters = () => {
    setSearchInput('');
    setTypeInput('');
    setErrorCodeInput('');
    setPage(0);
    setAppliedFilters({ search: '', transactionType: '', errorCode: '' });
  };

  const hasActiveFilters = Boolean(
    appliedFilters.search || appliedFilters.transactionType || appliedFilters.errorCode
  );

  return (
    <Box sx={{ maxWidth: 1200, mx: 'auto' }}>
      <Box
        sx={{
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'center',
          flexWrap: 'wrap',
          gap: 2,
          mb: 3,
        }}
      >
        <Box>
          <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
            Failed Transactions
          </Typography>
          <Typography variant="body2" color="text.secondary">
            Audit log of rejected deposits, withdrawals, and transfers recorded by FailedTransactionService
          </Typography>
        </Box>
        <Tooltip title="Refresh failed transactions">
          <span>
            <IconButton
              onClick={loadFailedTransactions}
              disabled={loading}
              aria-label="Refresh failed transactions"
            >
              <RefreshIcon />
            </IconButton>
          </span>
        </Tooltip>
      </Box>

      {error && (
        <Alert
          severity="error"
          sx={{ mb: 3 }}
          action={
            <Button color="inherit" size="small" onClick={loadFailedTransactions}>
              Retry
            </Button>
          }
        >
          {error}
        </Alert>
      )}

      <Card sx={{ borderRadius: 3, mb: 3 }}>
        <CardContent>
          <Box
            component="form"
            onSubmit={handleApplyFilters}
            sx={{ display: 'flex', flexWrap: 'wrap', gap: 2, alignItems: 'center' }}
          >
            <TextField
              size="small"
              label="Search"
              placeholder="Reference, account number, or reason..."
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              sx={{ minWidth: 260, flex: 1 }}
              InputProps={{
                startAdornment: (
                  <InputAdornment position="start">
                    <SearchIcon fontSize="small" color="action" />
                  </InputAdornment>
                ),
                endAdornment: searchInput ? (
                  <InputAdornment position="end">
                    <IconButton size="small" onClick={() => setSearchInput('')} aria-label="Clear search">
                      <ClearIcon fontSize="small" />
                    </IconButton>
                  </InputAdornment>
                ) : null,
              }}
            />
            <TextField
              select
              size="small"
              label="Type"
              value={typeInput}
              onChange={(e) => setTypeInput(e.target.value)}
              sx={{ minWidth: 160 }}
            >
              {TRANSACTION_TYPES.map((t) => (
                <MenuItem key={t.value || 'all'} value={t.value}>
                  {t.label}
                </MenuItem>
              ))}
            </TextField>
            <TextField
              select
              size="small"
              label="Error Code"
              value={errorCodeInput}
              onChange={(e) => setErrorCodeInput(e.target.value)}
              sx={{ minWidth: 200 }}
            >
              {ERROR_CODES.map((c) => (
                <MenuItem key={c.value || 'all'} value={c.value}>
                  {c.label}
                </MenuItem>
              ))}
            </TextField>
            <Button type="submit" variant="contained" disabled={loading}>
              Apply
            </Button>
            {hasActiveFilters && (
              <Button variant="outlined" onClick={handleClearFilters} disabled={loading}>
                Clear
              </Button>
            )}
          </Box>
        </CardContent>
      </Card>

      <Card sx={{ borderRadius: 3 }}>
        <CardContent sx={{ p: 0 }}>
          {loading && failedTxns.length === 0 ? (
            <Box sx={{ display: 'flex', justifyContent: 'center', py: 8 }}>
              <CircularProgress />
            </Box>
          ) : failedTxns.length === 0 ? (
            <Box sx={{ textAlign: 'center', py: 8, px: 2 }}>
              <WarningAmberIcon sx={{ fontSize: 48, color: 'text.disabled', mb: 1 }} />
              <Typography variant="h6" color="text.secondary">
                No failed transactions found
              </Typography>
              <Typography variant="body2" color="text.secondary">
                {hasActiveFilters
                  ? 'Try adjusting or clearing your search filters.'
                  : 'Rejected transaction attempts will appear here automatically.'}
              </Typography>
            </Box>
          ) : (
            <>
              <TableContainer>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Failed At</TableCell>
                      <TableCell>Reference</TableCell>
                      <TableCell>Type</TableCell>
                      <TableCell>Source Account</TableCell>
                      <TableCell>Target Account</TableCell>
                      <TableCell align="right">Amount</TableCell>
                      <TableCell>Error Code</TableCell>
                      <TableCell>Reason</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {failedTxns.map((item) => (
                      <TableRow key={item.id} hover>
                        <TableCell sx={{ whiteSpace: 'nowrap' }}>
                          {formatDateTime(item.failedAt)}
                        </TableCell>
                        <TableCell sx={{ fontFamily: 'monospace', fontSize: '0.8rem' }}>
                          {item.transactionReference}
                        </TableCell>
                        <TableCell>
                          <Chip
                            label={item.transactionType}
                            size="small"
                            color={getTypeColor(item.transactionType)}
                            variant="outlined"
                          />
                        </TableCell>
                        <TableCell sx={{ fontFamily: 'monospace', fontSize: '0.8rem' }}>
                          {item.sourceAccountNumber || '—'}
                        </TableCell>
                        <TableCell sx={{ fontFamily: 'monospace', fontSize: '0.8rem' }}>
                          {item.targetAccountNumber || '—'}
                        </TableCell>
                        <TableCell align="right" sx={{ fontWeight: 600 }}>
                          {formatMoney(item.amount)}
                        </TableCell>
                        <TableCell>
                          <Chip label={item.errorCode} size="small" color="error" />
                        </TableCell>
                        <TableCell sx={{ maxWidth: 280 }}>{item.errorMessage}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
              <TablePagination
                component="div"
                count={totalElements}
                page={page}
                onPageChange={(_, nextPage) => setPage(nextPage)}
                rowsPerPage={rowsPerPage}
                onRowsPerPageChange={(e) => {
                  setRowsPerPage(parseInt(e.target.value, 10));
                  setPage(0);
                }}
                rowsPerPageOptions={[10, 20, 50]}
              />
            </>
          )}
        </CardContent>
      </Card>
    </Box>
  );
}
