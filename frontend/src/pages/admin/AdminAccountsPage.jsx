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
  Snackbar,
  MenuItem,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import SearchIcon from '@mui/icons-material/Search';
import ClearIcon from '@mui/icons-material/Clear';
import VisibilityIcon from '@mui/icons-material/Visibility';
import RefreshIcon from '@mui/icons-material/Refresh';
import { searchAccounts, createAccount } from '../../services/api';
import CreateAccountDialog from '../../components/admin/CreateAccountDialog';
import AccountDetailsDialog from '../../components/admin/AccountDetailsDialog';

const ACCOUNT_TYPES = [
  { value: '', label: 'All Types' },
  { value: 'CHECKING', label: 'Checking' },
  { value: 'SAVINGS', label: 'Savings' },
  { value: 'MONEY_MARKET', label: 'Money Market' },
  { value: 'CERTIFICATE_OF_DEPOSIT', label: 'Certificate of Deposit' },
];

const ACCOUNT_STATUSES = [
  { value: '', label: 'All Statuses' },
  { value: 'ACTIVE', label: 'Active' },
  { value: 'DORMANT', label: 'Dormant' },
  { value: 'FROZEN', label: 'Frozen' },
  { value: 'CLOSED', label: 'Closed' },
];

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

function formatDate(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleDateString();
}

export default function AdminAccountsPage() {
  const [accounts, setAccounts] = useState([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(10);

  const [searchInput, setSearchInput] = useState('');
  const [activeSearch, setActiveSearch] = useState('');
  const [accountTypeFilter, setAccountTypeFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');

  const [createOpen, setCreateOpen] = useState(false);
  const [detailsOpen, setDetailsOpen] = useState(false);
  const [selectedAccountId, setSelectedAccountId] = useState(null);

  const loadAccounts = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await searchAccounts({
        search: activeSearch,
        accountType: accountTypeFilter,
        status: statusFilter,
        page,
        size: rowsPerPage,
      });
      setAccounts(Array.isArray(data?.content) ? data.content : []);
      setTotalElements(typeof data?.totalElements === 'number' ? data.totalElements : 0);
    } catch (err) {
      setError(
        err?.response?.data?.message ||
          err?.message ||
          'Failed to load accounts.'
      );
      setAccounts([]);
      setTotalElements(0);
    } finally {
      setLoading(false);
    }
  }, [activeSearch, accountTypeFilter, statusFilter, page, rowsPerPage]);

  useEffect(() => {
    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setLoading(true);
          setError('');
        }
        return searchAccounts({
          search: activeSearch,
          accountType: accountTypeFilter,
          status: statusFilter,
          page,
          size: rowsPerPage,
        });
      })
      .then((data) => {
        if (isMounted) {
          setAccounts(Array.isArray(data?.content) ? data.content : []);
          setTotalElements(typeof data?.totalElements === 'number' ? data.totalElements : 0);
        }
      })
      .catch((err) => {
        if (isMounted) {
          setError(
            err?.response?.data?.message ||
              err?.message ||
              'Failed to load accounts.'
          );
          setAccounts([]);
          setTotalElements(0);
        }
      })
      .finally(() => {
        if (isMounted) setLoading(false);
      });

    return () => {
      isMounted = false;
    };
  }, [activeSearch, accountTypeFilter, statusFilter, page, rowsPerPage]);

  const handleSearchSubmit = (e) => {
    e.preventDefault();
    setPage(0);
    setActiveSearch(searchInput.trim());
  };

  const handleClearFilters = () => {
    setSearchInput('');
    setActiveSearch('');
    setAccountTypeFilter('');
    setStatusFilter('');
    setPage(0);
  };

  const handleCreateAccount = async (payload) => {
    const created = await createAccount(payload);
    setCreateOpen(false);
    setPage(0);
    setSuccessMessage(`Account ${created.accountNumber} created successfully.`);
    await loadAccounts();
  };

  const handleStatusUpdated = async (updated) => {
    setSuccessMessage(`Account ${updated.accountNumber} status updated to ${updated.status}.`);
    await loadAccounts();
  };

  const hasFilters = Boolean(activeSearch || accountTypeFilter || statusFilter);

  return (
    <Box sx={{ maxWidth: 1200, mx: 'auto' }}>
      <Box
        sx={{
          display: 'flex',
          flexWrap: 'wrap',
          justifyContent: 'space-between',
          alignItems: 'center',
          gap: 2,
          mb: 3,
        }}
      >
        <Box>
          <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
            Account Management
          </Typography>
          <Typography variant="body2" color="text.secondary">
            Create bank accounts, inspect balances, and manage account statuses
          </Typography>
        </Box>
        <Button
          variant="contained"
          color="secondary"
          startIcon={<AddIcon />}
          onClick={() => setCreateOpen(true)}
        >
          New Account
        </Button>
      </Box>

      <Card sx={{ mb: 3 }}>
        <CardContent sx={{ p: 2.5 }}>
          <Box
            component="form"
            onSubmit={handleSearchSubmit}
            sx={{ display: 'flex', flexWrap: 'wrap', gap: 1.5, alignItems: 'center' }}
          >
            <TextField
              size="small"
              placeholder="Search by account #, customer name, email, or ID..."
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              sx={{ flexGrow: 1, minWidth: 240 }}
              slotProps={{
                input: {
                  startAdornment: (
                    <InputAdornment position="start">
                      <SearchIcon fontSize="small" color="action" />
                    </InputAdornment>
                  ),
                  endAdornment: searchInput ? (
                    <InputAdornment position="end">
                      <IconButton
                        size="small"
                        aria-label="Clear search"
                        onClick={() => {
                          setSearchInput('');
                          setActiveSearch('');
                          setPage(0);
                        }}
                      >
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
              label="Account Type"
              value={accountTypeFilter}
              onChange={(e) => {
                setAccountTypeFilter(e.target.value);
                setPage(0);
              }}
              sx={{ minWidth: 180 }}
            >
              {ACCOUNT_TYPES.map((t) => (
                <MenuItem key={t.value || 'ALL'} value={t.value}>
                  {t.label}
                </MenuItem>
              ))}
            </TextField>

            <TextField
              select
              size="small"
              label="Status"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value);
                setPage(0);
              }}
              sx={{ minWidth: 150 }}
            >
              {ACCOUNT_STATUSES.map((s) => (
                <MenuItem key={s.value || 'ALL'} value={s.value}>
                  {s.label}
                </MenuItem>
              ))}
            </TextField>

            <Button type="submit" variant="contained" color="primary" disabled={loading}>
              Search
            </Button>
            {hasFilters && (
              <Button variant="text" onClick={handleClearFilters} disabled={loading}>
                Clear
              </Button>
            )}
            <Tooltip title="Refresh accounts">
              <span>
                <IconButton onClick={loadAccounts} disabled={loading} aria-label="Refresh accounts">
                  <RefreshIcon />
                </IconButton>
              </span>
            </Tooltip>
          </Box>
        </CardContent>
      </Card>

      {error && (
        <Alert severity="error" sx={{ mb: 3 }} role="alert">
          {error}
        </Alert>
      )}

      <Card>
        <CardContent sx={{ p: 0 }}>
          {loading ? (
            <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', py: 6, gap: 2 }}>
              <CircularProgress size={28} color="secondary" />
              <Typography variant="body2" color="text.secondary">
                Loading accounts...
              </Typography>
            </Box>
          ) : accounts.length === 0 ? (
            <Box sx={{ textAlign: 'center', py: 6, px: 2 }}>
              <Typography variant="h6" sx={{ fontWeight: 600, mb: 1 }}>
                {hasFilters ? 'No matching accounts found' : 'No bank accounts created yet'}
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 2.5 }}>
                {hasFilters
                  ? 'Try adjusting your search or filter criteria.'
                  : 'Create the first bank account for an active customer.'}
              </Typography>
              {hasFilters ? (
                <Button variant="outlined" onClick={handleClearFilters}>
                  Clear Filters
                </Button>
              ) : (
                <Button variant="contained" color="secondary" startIcon={<AddIcon />} onClick={() => setCreateOpen(true)}>
                  New Account
                </Button>
              )}
            </Box>
          ) : (
            <>
              <TableContainer>
                <Table>
                  <TableHead>
                    <TableRow sx={{ '& th': { fontWeight: 600, color: 'text.secondary' } }}>
                      <TableCell>Account Number</TableCell>
                      <TableCell>Customer</TableCell>
                      <TableCell>Type</TableCell>
                      <TableCell align="right">Balance</TableCell>
                      <TableCell>Status</TableCell>
                      <TableCell>Created</TableCell>
                      <TableCell align="right">Actions</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {accounts.map((acc) => (
                      <TableRow key={acc.id} hover>
                        <TableCell sx={{ fontWeight: 700 }}>{acc.accountNumber}</TableCell>
                        <TableCell>
                          <Typography variant="body2" sx={{ fontWeight: 600 }}>
                            {acc.customerName || `Customer #${acc.customerId}`}
                          </Typography>
                          <Typography variant="caption" color="text.secondary">
                            ID: #{acc.customerId}
                          </Typography>
                        </TableCell>
                        <TableCell>{acc.accountType}</TableCell>
                        <TableCell align="right" sx={{ fontWeight: 600 }}>
                          {formatMoney(acc.balance, acc.currency)}
                        </TableCell>
                        <TableCell>
                          <Chip
                            label={acc.status}
                            size="small"
                            color={getStatusColor(acc.status)}
                          />
                        </TableCell>
                        <TableCell sx={{ color: 'text.secondary', fontSize: '0.85rem' }}>
                          {formatDate(acc.createdAt)}
                        </TableCell>
                        <TableCell align="right">
                          <Tooltip title="View account details & manage status">
                            <IconButton
                              size="small"
                              aria-label={`View account ${acc.accountNumber}`}
                              onClick={() => {
                                setSelectedAccountId(acc.id);
                                setDetailsOpen(true);
                              }}
                            >
                              <VisibilityIcon fontSize="small" />
                            </IconButton>
                          </Tooltip>
                        </TableCell>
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
                rowsPerPageOptions={[5, 10, 25]}
              />
            </>
          )}
        </CardContent>
      </Card>

      {createOpen && (
        <CreateAccountDialog
          open={createOpen}
          onClose={() => setCreateOpen(false)}
          onSubmit={handleCreateAccount}
        />
      )}

      <AccountDetailsDialog
        open={detailsOpen}
        accountId={selectedAccountId}
        onClose={() => setDetailsOpen(false)}
        onStatusUpdated={handleStatusUpdated}
      />

      <Snackbar
        open={Boolean(successMessage)}
        autoHideDuration={4500}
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
