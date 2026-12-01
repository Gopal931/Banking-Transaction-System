import { useState, useEffect } from 'react';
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
import VisibilityIcon from '@mui/icons-material/Visibility';
import RefreshIcon from '@mui/icons-material/Refresh';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLong';
import { searchAdminTransactions } from '../../services/api';
import AdminTransactionDetailsDialog from '../../components/admin/AdminTransactionDetailsDialog';

const TRANSACTION_TYPES = [
  { value: '', label: 'All Types' },
  { value: 'DEPOSIT', label: 'Deposit' },
  { value: 'WITHDRAWAL', label: 'Withdrawal' },
  { value: 'TRANSFER', label: 'Transfer' },
];

const TRANSACTION_STATUSES = [
  { value: '', label: 'All Statuses' },
  { value: 'SUCCESS', label: 'Success' },
  { value: 'PENDING', label: 'Pending' },
  { value: 'FAILED', label: 'Failed' },
  { value: 'REVERSED', label: 'Reversed' },
];

const SORT_FIELDS = [
  { value: 'createdAt', label: 'Date / Time' },
  { value: 'amount', label: 'Amount' },
  { value: 'id', label: 'Transaction ID' },
  { value: 'transactionType', label: 'Type' },
  { value: 'status', label: 'Status' },
];

const SORT_DIRECTIONS = [
  { value: 'desc', label: 'Descending' },
  { value: 'asc', label: 'Ascending' },
];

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

export default function AdminTransactionsPage() {
  const [transactions, setTransactions] = useState([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(10);

  const [searchInput, setSearchInput] = useState('');
  const [typeInput, setTypeInput] = useState('');
  const [statusInput, setStatusInput] = useState('');
  const [startDateInput, setStartDateInput] = useState('');
  const [endDateInput, setEndDateInput] = useState('');
  const [sortByInput, setSortByInput] = useState('createdAt');
  const [sortDirInput, setSortDirInput] = useState('desc');

  const [appliedFilters, setAppliedFilters] = useState({
    search: '',
    transactionType: '',
    status: '',
    startDate: '',
    endDate: '',
    sortBy: 'createdAt',
    sortDir: 'desc',
  });

  const [filterError, setFilterError] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [refreshTick, setRefreshTick] = useState(0);

  const [detailsOpen, setDetailsOpen] = useState(false);
  const [selectedTx, setSelectedTx] = useState(null);

  useEffect(() => {
    let cancelled = false;
    searchAdminTransactions({
      ...appliedFilters,
      page,
      size: rowsPerPage,
    })
      .then((data) => {
        if (!cancelled) {
          setTransactions(Array.isArray(data?.content) ? data.content : []);
          setTotalElements(typeof data?.totalElements === 'number' ? data.totalElements : 0);
          setError('');
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setError(
            err?.response?.data?.message ||
              err?.message ||
              'Failed to load transactions.'
          );
          setTransactions([]);
          setTotalElements(0);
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
  }, [appliedFilters, page, rowsPerPage, refreshTick]);

  const loadTransactions = () => {
    setLoading(true);
    setError('');
    setRefreshTick((prev) => prev + 1);
  };

  const handleApplyFilters = (event) => {
    event?.preventDefault();
    if (startDateInput && endDateInput && startDateInput > endDateInput) {
      setFilterError('Start date cannot be after end date.');
      return;
    }
    setFilterError('');
    setPage(0);
    setAppliedFilters({
      search: searchInput.trim(),
      transactionType: typeInput,
      status: statusInput,
      startDate: startDateInput,
      endDate: endDateInput,
      sortBy: sortByInput,
      sortDir: sortDirInput,
    });
  };

  const handleResetFilters = () => {
    setSearchInput('');
    setTypeInput('');
    setStatusInput('');
    setStartDateInput('');
    setEndDateInput('');
    setSortByInput('createdAt');
    setSortDirInput('desc');
    setFilterError('');
    setPage(0);
    setAppliedFilters({
      search: '',
      transactionType: '',
      status: '',
      startDate: '',
      endDate: '',
      sortBy: 'createdAt',
      sortDir: 'desc',
    });
  };

  const handleClearSearch = () => {
    setSearchInput('');
    setPage(0);
    setAppliedFilters((prev) => ({ ...prev, search: '' }));
  };

  const handleOpenDetails = (tx) => {
    setSelectedTx(tx);
    setDetailsOpen(true);
  };

  return (
    <Box>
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
            <ReceiptLongIcon color="primary" />
            <Typography variant="h4" sx={{ fontWeight: 700 }}>
              Transaction Management
            </Typography>
          </Box>
          <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
            Search, filter, sort, and inspect all banking transactions across customers and accounts.
          </Typography>
        </Box>

        <Button
          variant="outlined"
          startIcon={<RefreshIcon />}
          onClick={loadTransactions}
          disabled={loading}
        >
          Refresh
        </Button>
      </Box>

      <Card sx={{ mb: 3 }}>
        <CardContent>
          <Box
            component="form"
            onSubmit={handleApplyFilters}
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', md: 'repeat(4, 1fr)' },
              gap: 2,
              alignItems: 'center',
            }}
          >
            <TextField
              size="small"
              label="Search"
              placeholder="Reference, ID, account #, customer..."
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              sx={{ gridColumn: { xs: 'span 1', md: 'span 2' } }}
              slotProps={{
                input: {
                  startAdornment: (
                    <InputAdornment position="start">
                      <SearchIcon fontSize="small" color="action" />
                    </InputAdornment>
                  ),
                  endAdornment: searchInput ? (
                    <InputAdornment position="end">
                      <IconButton size="small" aria-label="Clear search" onClick={handleClearSearch}>
                        <ClearIcon fontSize="small" />
                      </IconButton>
                    </InputAdornment>
                  ) : null,
                },
              }}
            />

            <TextField
              select
              size="small"
              label="Transaction Type"
              value={typeInput}
              onChange={(e) => setTypeInput(e.target.value)}
            >
              {TRANSACTION_TYPES.map((opt) => (
                <MenuItem key={opt.value || 'all'} value={opt.value}>
                  {opt.label}
                </MenuItem>
              ))}
            </TextField>

            <TextField
              select
              size="small"
              label="Status"
              value={statusInput}
              onChange={(e) => setStatusInput(e.target.value)}
            >
              {TRANSACTION_STATUSES.map((opt) => (
                <MenuItem key={opt.value || 'all'} value={opt.value}>
                  {opt.label}
                </MenuItem>
              ))}
            </TextField>

            <TextField
              size="small"
              label="Start Date"
              type="date"
              value={startDateInput}
              onChange={(e) => setStartDateInput(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }}
            />

            <TextField
              size="small"
              label="End Date"
              type="date"
              value={endDateInput}
              onChange={(e) => setEndDateInput(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }}
            />

            <TextField
              select
              size="small"
              label="Sort By"
              value={sortByInput}
              onChange={(e) => setSortByInput(e.target.value)}
            >
              {SORT_FIELDS.map((opt) => (
                <MenuItem key={opt.value} value={opt.value}>
                  {opt.label}
                </MenuItem>
              ))}
            </TextField>

            <TextField
              select
              size="small"
              label="Order"
              value={sortDirInput}
              onChange={(e) => setSortDirInput(e.target.value)}
            >
              {SORT_DIRECTIONS.map((opt) => (
                <MenuItem key={opt.value} value={opt.value}>
                  {opt.label}
                </MenuItem>
              ))}
            </TextField>

            <Box sx={{ display: 'flex', gap: 1, gridColumn: { xs: 'span 1', md: 'span 4' }, justifyContent: 'flex-end' }}>
              <Button type="button" variant="outlined" onClick={handleResetFilters} disabled={loading}>
                Reset
              </Button>
              <Button type="submit" variant="contained" disabled={loading}>
                Apply Filters
              </Button>
            </Box>
          </Box>

          {filterError && (
            <Alert severity="warning" sx={{ mt: 2 }}>
              {filterError}
            </Alert>
          )}
        </CardContent>
      </Card>

      {error && (
        <Alert
          severity="error"
          sx={{ mb: 3 }}
          action={
            <Button color="inherit" size="small" onClick={loadTransactions} disabled={loading}>
              Retry
            </Button>
          }
        >
          {error}
        </Alert>
      )}

      <Card>
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell sx={{ fontWeight: 700 }}>Reference</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Type</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Status</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Source Account</TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Destination Account</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">
                  Amount
                </TableCell>
                <TableCell sx={{ fontWeight: 700 }}>Timestamp</TableCell>
                <TableCell sx={{ fontWeight: 700 }} align="right">
                  Actions
                </TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {loading ? (
                <TableRow>
                  <TableCell colSpan={8} align="center" sx={{ py: 5 }}>
                    <CircularProgress size={32} />
                    <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                      Loading transactions...
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : transactions.length === 0 ? (
                <TableRow>
                  <TableCell colSpan={8} align="center" sx={{ py: 5 }}>
                    <Typography variant="body1" sx={{ fontWeight: 600 }}>
                      No transactions found
                    </Typography>
                    <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
                      Try adjusting your search query, date range, type, or status filters.
                    </Typography>
                  </TableCell>
                </TableRow>
              ) : (
                transactions.map((tx) => (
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
                      {tx.sourceAccountNumber ? (
                        <Box>
                          <Typography variant="body2" sx={{ fontWeight: 500 }}>
                            {tx.sourceAccountNumber}
                          </Typography>
                          {tx.sourceCustomerName && (
                            <Typography variant="caption" color="text.secondary">
                              {tx.sourceCustomerName}
                            </Typography>
                          )}
                        </Box>
                      ) : tx.sourceAccountId ? (
                        `#${tx.sourceAccountId}`
                      ) : (
                        '—'
                      )}
                    </TableCell>
                    <TableCell>
                      {tx.targetAccountNumber ? (
                        <Box>
                          <Typography variant="body2" sx={{ fontWeight: 500 }}>
                            {tx.targetAccountNumber}
                          </Typography>
                          {tx.targetCustomerName && (
                            <Typography variant="caption" color="text.secondary">
                              {tx.targetCustomerName}
                            </Typography>
                          )}
                        </Box>
                      ) : tx.targetAccountId ? (
                        `#${tx.targetAccountId}`
                      ) : (
                        '—'
                      )}
                    </TableCell>
                    <TableCell align="right" sx={{ fontWeight: 700 }}>
                      {formatMoney(tx.amount, tx.currency)}
                    </TableCell>
                    <TableCell>{formatDateTime(tx.createdAt)}</TableCell>
                    <TableCell align="right">
                      <Tooltip title="View transaction details">
                        <IconButton
                          size="small"
                          color="primary"
                          onClick={() => handleOpenDetails(tx)}
                          aria-label={`View transaction ${tx.transactionReference}`}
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

        <TablePagination
          component="div"
          count={totalElements}
          page={page}
          onPageChange={(_, newPage) => setPage(newPage)}
          rowsPerPage={rowsPerPage}
          onRowsPerPageChange={(e) => {
            setRowsPerPage(parseInt(e.target.value, 10));
            setPage(0);
          }}
          rowsPerPageOptions={[5, 10, 25, 50]}
        />
      </Card>

      <AdminTransactionDetailsDialog
        open={detailsOpen}
        transaction={selectedTx}
        onClose={() => setDetailsOpen(false)}
      />
    </Box>
  );
}
