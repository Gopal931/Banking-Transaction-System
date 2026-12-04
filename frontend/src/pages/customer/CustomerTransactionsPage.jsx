import { useEffect, useState, useCallback } from 'react';
import {
  Box,
  Card,
  CardContent,
  Typography,
  Alert,
  CircularProgress,
  Button,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TablePagination,
  Chip,
  FormControl,
  InputLabel,
  Select,
  MenuItem,
  TextField,
  IconButton,
  Tooltip,
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Divider,
  Tabs,
  Tab,
} from '@mui/material';
import { useNavigate, useSearchParams } from 'react-router-dom';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLong';
import WarningAmberIcon from '@mui/icons-material/WarningAmber';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import VisibilityIcon from '@mui/icons-material/Visibility';
import RefreshIcon from '@mui/icons-material/Refresh';
import {
  getMyAccounts,
  getAccountTransactions,
  getTransactionById,
  getMyFailedTransactions,
} from '../../services/api';

const TRANSACTION_TYPES = [
  { value: '', label: 'All Types' },
  { value: 'DEPOSIT', label: 'Deposit' },
  { value: 'WITHDRAWAL', label: 'Withdrawal' },
  { value: 'TRANSFER', label: 'Transfer' },
];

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

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString();
}

function getDirectionLabel(txn, selectedAccountId) {
  const numericId = Number(selectedAccountId);
  if (txn.transactionType === 'DEPOSIT') return { sign: '+', color: 'success.main', label: 'Credit' };
  if (txn.transactionType === 'WITHDRAWAL') return { sign: '-', color: 'error.main', label: 'Debit' };
  if (txn.transactionType === 'TRANSFER') {
    if (txn.targetAccountId === numericId && txn.sourceAccountId !== numericId) {
      return { sign: '+', color: 'success.main', label: 'Incoming' };
    }
    return { sign: '-', color: 'error.main', label: 'Outgoing' };
  }
  return { sign: '', color: 'text.primary', label: txn.transactionType };
}

export default function CustomerTransactionsPage() {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const urlAccountId = searchParams.get('accountId') || '';

  const [accounts, setAccounts] = useState([]);
  const [selectedAccountId, setSelectedAccountId] = useState(urlAccountId);

  const [typeFilterInput, setTypeFilterInput] = useState('');
  const [startDateInput, setStartDateInput] = useState('');
  const [endDateInput, setEndDateInput] = useState('');

  const [appliedFilters, setAppliedFilters] = useState({
    transactionType: '',
    startDate: '',
    endDate: '',
  });
  const [filterError, setFilterError] = useState('');

  const [transactions, setTransactions] = useState([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(10);
  const [loadingAccounts, setLoadingAccounts] = useState(true);
  const [loadingTx, setLoadingTx] = useState(false);
  const [error, setError] = useState('');

  const [txDetailsOpen, setTxDetailsOpen] = useState(false);
  const [txDetailsLoading, setTxDetailsLoading] = useState(false);
  const [txDetailsError, setTxDetailsError] = useState('');
  const [selectedTx, setSelectedTx] = useState(null);

  const [activeTab, setActiveTab] = useState('ledger');
  const [failedTxns, setFailedTxns] = useState([]);
  const [failedTotal, setFailedTotal] = useState(0);
  const [failedPage, setFailedPage] = useState(0);
  const [failedRowsPerPage, setFailedRowsPerPage] = useState(10);
  const [failedTypeFilter, setFailedTypeFilter] = useState('');
  const [loadingFailed, setLoadingFailed] = useState(false);
  const [failedError, setFailedError] = useState('');

  const loadAccounts = useCallback(async () => {
    setLoadingAccounts(true);
    setError('');
    try {
      const list = await getMyAccounts();
      const safeList = Array.isArray(list) ? list : [];
      setAccounts(safeList);
      if (safeList.length > 0) {
        const matched = safeList.find((a) => String(a.id) === urlAccountId);
        const resolvedId = String((matched || safeList[0]).id);
        setSelectedAccountId(resolvedId);
        if (urlAccountId !== resolvedId) {
          setSearchParams({ accountId: resolvedId }, { replace: true });
        }
      } else {
        setSelectedAccountId('');
      }
    } catch (err) {
      setError(err?.response?.data?.message || err?.message || 'Unable to load accounts.');
    } finally {
      setLoadingAccounts(false);
    }
  }, [urlAccountId, setSearchParams]);

  useEffect(() => {
    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setLoadingAccounts(true);
          setError('');
        }
        return getMyAccounts();
      })
      .then((list) => {
        if (!isMounted) return;
        const safeList = Array.isArray(list) ? list : [];
        setAccounts(safeList);
        if (safeList.length > 0) {
          const matched = safeList.find((a) => String(a.id) === urlAccountId);
          const resolvedId = String((matched || safeList[0]).id);
          setSelectedAccountId(resolvedId);
          if (urlAccountId !== resolvedId) {
            setSearchParams({ accountId: resolvedId }, { replace: true });
          }
        } else {
          setSelectedAccountId('');
        }
      })
      .catch((err) => {
        if (isMounted) {
          setError(err?.response?.data?.message || err?.message || 'Unable to load accounts.');
        }
      })
      .finally(() => {
        if (isMounted) setLoadingAccounts(false);
      });

    return () => {
      isMounted = false;
    };
  }, [urlAccountId, setSearchParams]);

  const loadTransactions = useCallback(async () => {
    if (!selectedAccountId) return;
    setLoadingTx(true);
    setError('');
    try {
      const txPage = await getAccountTransactions(selectedAccountId, {
        page,
        size: rowsPerPage,
        transactionType: appliedFilters.transactionType,
        startDate: appliedFilters.startDate,
        endDate: appliedFilters.endDate,
      });
      setTransactions(Array.isArray(txPage?.content) ? txPage.content : []);
      setTotalElements(typeof txPage?.totalElements === 'number' ? txPage.totalElements : 0);
    } catch (err) {
      setError(err?.response?.data?.message || err?.message || 'Unable to load transactions.');
      setTransactions([]);
      setTotalElements(0);
    } finally {
      setLoadingTx(false);
    }
  }, [selectedAccountId, page, rowsPerPage, appliedFilters]);

  useEffect(() => {
    if (!selectedAccountId) {
      return undefined;
    }

    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setLoadingTx(true);
          setError('');
        }
        return getAccountTransactions(selectedAccountId, {
          page,
          size: rowsPerPage,
          transactionType: appliedFilters.transactionType,
          startDate: appliedFilters.startDate,
          endDate: appliedFilters.endDate,
        });
      })
      .then((txPage) => {
        if (!isMounted) return;
        setTransactions(Array.isArray(txPage?.content) ? txPage.content : []);
        setTotalElements(typeof txPage?.totalElements === 'number' ? txPage.totalElements : 0);
      })
      .catch((err) => {
        if (isMounted) {
          setError(err?.response?.data?.message || err?.message || 'Unable to load transactions.');
          setTransactions([]);
          setTotalElements(0);
        }
      })
      .finally(() => {
        if (isMounted) setLoadingTx(false);
      });

    return () => {
      isMounted = false;
    };
  }, [selectedAccountId, page, rowsPerPage, appliedFilters]);

  const loadFailedTransactions = useCallback(async () => {
    setLoadingFailed(true);
    setFailedError('');
    try {
      const data = await getMyFailedTransactions({
        transactionType: failedTypeFilter,
        page: failedPage,
        size: failedRowsPerPage,
      });
      setFailedTxns(Array.isArray(data?.content) ? data.content : []);
      setFailedTotal(typeof data?.totalElements === 'number' ? data.totalElements : 0);
    } catch (err) {
      setFailedError(
        err?.response?.data?.message || err?.message || 'Unable to load failed transaction attempts.'
      );
      setFailedTxns([]);
      setFailedTotal(0);
    } finally {
      setLoadingFailed(false);
    }
  }, [failedTypeFilter, failedPage, failedRowsPerPage]);

  useEffect(() => {
    if (activeTab === 'failed') {
      loadFailedTransactions();
    }
  }, [activeTab, loadFailedTransactions]);

  const handleAccountChange = (nextId) => {
    setSelectedAccountId(nextId);
    setPage(0);
    setSearchParams({ accountId: nextId });
  };

  const handleApplyFilters = (e) => {
    e.preventDefault();
    setFilterError('');
    if (startDateInput && endDateInput && startDateInput > endDateInput) {
      setFilterError('Start date cannot be after end date.');
      return;
    }
    setPage(0);
    setAppliedFilters({
      transactionType: typeFilterInput,
      startDate: startDateInput,
      endDate: endDateInput,
    });
  };

  const handleClearFilters = () => {
    setTypeFilterInput('');
    setStartDateInput('');
    setEndDateInput('');
    setFilterError('');
    setPage(0);
    setAppliedFilters({ transactionType: '', startDate: '', endDate: '' });
  };

  const handleOpenTxDetails = async (txId) => {
    setTxDetailsOpen(true);
    setTxDetailsLoading(true);
    setTxDetailsError('');
    setSelectedTx(null);
    try {
      const detail = await getTransactionById(txId);
      setSelectedTx(detail);
    } catch (err) {
      setTxDetailsError(
        err?.response?.data?.message || err?.message || 'Unable to load transaction details.'
      );
    } finally {
      setTxDetailsLoading(false);
    }
  };

  const hasActiveFilters = Boolean(
    appliedFilters.transactionType || appliedFilters.startDate || appliedFilters.endDate
  );

  return (
    <Box sx={{ maxWidth: 1150, mx: 'auto' }}>
      <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 3 }}>
        <Box>
          <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
            Transaction History
          </Typography>
          <Typography variant="body2" color="text.secondary">
            Paginated transaction ledger for your assigned bank accounts
          </Typography>
        </Box>
        <Tooltip title="Refresh">
          <span>
            <IconButton
              onClick={
                activeTab === 'failed'
                  ? loadFailedTransactions
                  : accounts.length === 0
                    ? loadAccounts
                    : loadTransactions
              }
              disabled={loadingAccounts || loadingTx || loadingFailed}
              aria-label="Refresh transactions"
            >
              <RefreshIcon />
            </IconButton>
          </span>
        </Tooltip>
      </Box>

      <Tabs
        value={activeTab}
        onChange={(_, nextTab) => setActiveTab(nextTab)}
        sx={{ mb: 3, borderBottom: 1, borderColor: 'divider' }}
      >
        <Tab value="ledger" label="Account Transactions" />
        <Tab value="failed" label="Failed Attempts" />
      </Tabs>

      {activeTab === 'failed' ? (
        <Card sx={{ borderRadius: 3 }}>
          <CardContent>
            <Box
              sx={{
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                flexWrap: 'wrap',
                gap: 2,
                mb: 2,
              }}
            >
              <Typography variant="subtitle1" sx={{ fontWeight: 600 }}>
                Failed Transaction Attempts
              </Typography>
              <FormControl size="small" sx={{ minWidth: 180 }}>
                <InputLabel id="failed-type-label">Type</InputLabel>
                <Select
                  labelId="failed-type-label"
                  label="Type"
                  value={failedTypeFilter}
                  onChange={(e) => {
                    setFailedTypeFilter(e.target.value);
                    setFailedPage(0);
                  }}
                >
                  {TRANSACTION_TYPES.map((t) => (
                    <MenuItem key={t.value || 'all'} value={t.value}>
                      {t.label}
                    </MenuItem>
                  ))}
                </Select>
              </FormControl>
            </Box>

            {failedError && (
              <Alert severity="error" sx={{ mb: 2 }}>
                {failedError}
              </Alert>
            )}

            {loadingFailed ? (
              <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
                <CircularProgress size={28} />
              </Box>
            ) : failedTxns.length === 0 ? (
              <Box sx={{ textAlign: 'center', py: 6 }}>
                <WarningAmberIcon sx={{ fontSize: 44, color: 'text.disabled', mb: 1 }} />
                <Typography variant="subtitle1" color="text.secondary">
                  No failed transaction attempts found
                </Typography>
                <Typography variant="body2" color="text.secondary">
                  Rejected deposits, withdrawals, or transfers on your accounts appear here.
                </Typography>
              </Box>
            ) : (
              <>
                <TableContainer>
                  <Table size="small">
                    <TableHead>
                      <TableRow>
                        <TableCell>Date / Time</TableCell>
                        <TableCell>Reference</TableCell>
                        <TableCell>Type</TableCell>
                        <TableCell>Source</TableCell>
                        <TableCell>Target</TableCell>
                        <TableCell align="right">Amount</TableCell>
                        <TableCell>Error</TableCell>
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
                            <Chip label={item.transactionType} size="small" variant="outlined" />
                          </TableCell>
                          <TableCell sx={{ fontFamily: 'monospace', fontSize: '0.8rem' }}>
                            {item.sourceAccountNumber ? maskAccountNumber(item.sourceAccountNumber) : '—'}
                          </TableCell>
                          <TableCell sx={{ fontFamily: 'monospace', fontSize: '0.8rem' }}>
                            {item.targetAccountNumber ? maskAccountNumber(item.targetAccountNumber) : '—'}
                          </TableCell>
                          <TableCell align="right" sx={{ fontWeight: 600 }}>
                            {formatMoney(item.amount)}
                          </TableCell>
                          <TableCell>
                            <Chip label={item.errorCode} size="small" color="error" />
                          </TableCell>
                          <TableCell>{item.errorMessage}</TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TableContainer>
                <TablePagination
                  component="div"
                  count={failedTotal}
                  page={failedPage}
                  onPageChange={(_, next) => setFailedPage(next)}
                  rowsPerPage={failedRowsPerPage}
                  onRowsPerPageChange={(e) => {
                    setFailedRowsPerPage(parseInt(e.target.value, 10));
                    setFailedPage(0);
                  }}
                  rowsPerPageOptions={[5, 10, 25]}
                />
              </>
            )}
          </CardContent>
        </Card>
      ) : (
        <>

      {error && (
        <Alert
          severity="error"
          sx={{ mb: 3 }}
          role="alert"
          action={
            <Button
              color="inherit"
              size="small"
              onClick={accounts.length === 0 ? loadAccounts : loadTransactions}
            >
              Retry
            </Button>
          }
        >
          {error}
        </Alert>
      )}

      <Card>
        <CardContent sx={{ p: 3 }}>
          {loadingAccounts ? (
            <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', py: 6, gap: 2 }}>
              <CircularProgress color="primary" />
              <Typography variant="body2" color="text.secondary">
                Loading accounts...
              </Typography>
            </Box>
          ) : accounts.length === 0 ? (
            <Box sx={{ textAlign: 'center', py: 5, px: 2 }}>
              <ReceiptLongIcon sx={{ fontSize: 52, color: 'text.disabled', mb: 1.5 }} />
              <Typography variant="h6" sx={{ fontWeight: 600, mb: 1 }}>
                No transactions available
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 520, mx: 'auto', mb: 3 }}>
                Your transactions will appear here once your bank account is assigned and you start using banking services.
              </Typography>
              <Button variant="outlined" startIcon={<ArrowBackIcon />} onClick={() => navigate('/customer/dashboard')}>
                Back to Dashboard
              </Button>
            </Box>
          ) : (
            <>
              {/* Account Selector & Filters */}
              <Box
                component="form"
                onSubmit={handleApplyFilters}
                sx={{ display: 'flex', flexWrap: 'wrap', gap: 1.5, alignItems: 'center', mb: 2.5 }}
              >
                <FormControl size="small" sx={{ minWidth: 240 }}>
                  <InputLabel id="tx-account-select-label">Account</InputLabel>
                  <Select
                    labelId="tx-account-select-label"
                    value={selectedAccountId}
                    label="Account"
                    onChange={(e) => handleAccountChange(e.target.value)}
                  >
                    {accounts.map((acc) => (
                      <MenuItem key={acc.id} value={String(acc.id)}>
                        {acc.accountType} ({maskAccountNumber(acc.accountNumber)})
                      </MenuItem>
                    ))}
                  </Select>
                </FormControl>

                <TextField
                  select
                  size="small"
                  label="Type"
                  value={typeFilterInput}
                  onChange={(e) => setTypeFilterInput(e.target.value)}
                  sx={{ minWidth: 150 }}
                >
                  {TRANSACTION_TYPES.map((t) => (
                    <MenuItem key={t.value || 'ALL'} value={t.value}>
                      {t.label}
                    </MenuItem>
                  ))}
                </TextField>

                <TextField
                  size="small"
                  label="From Date"
                  type="date"
                  value={startDateInput}
                  onChange={(e) => setStartDateInput(e.target.value)}
                  slotProps={{ inputLabel: { shrink: true } }}
                />

                <TextField
                  size="small"
                  label="To Date"
                  type="date"
                  value={endDateInput}
                  onChange={(e) => setEndDateInput(e.target.value)}
                  slotProps={{ inputLabel: { shrink: true } }}
                />

                <Button type="submit" variant="contained" color="primary" disabled={loadingTx}>
                  Apply
                </Button>
                {hasActiveFilters && (
                  <Button variant="text" onClick={handleClearFilters} disabled={loadingTx}>
                    Clear
                  </Button>
                )}
              </Box>

              {filterError && (
                <Alert severity="warning" sx={{ mb: 2 }}>
                  {filterError}
                </Alert>
              )}

              {loadingTx ? (
                <Box sx={{ display: 'flex', justifyContent: 'center', py: 5 }}>
                  <CircularProgress color="primary" />
                </Box>
              ) : transactions.length === 0 ? (
                <Alert severity="info">
                  {hasActiveFilters
                    ? 'No transactions match the selected filters.'
                    : 'No transactions have been recorded for this account yet.'}
                </Alert>
              ) : (
                <>
                  <TableContainer>
                    <Table>
                      <TableHead>
                        <TableRow sx={{ '& th': { fontWeight: 600, color: 'text.secondary' } }}>
                          <TableCell>Date</TableCell>
                          <TableCell>Reference</TableCell>
                          <TableCell>Type</TableCell>
                          <TableCell>Description</TableCell>
                          <TableCell align="right">Amount</TableCell>
                          <TableCell align="center">Status</TableCell>
                          <TableCell align="right">Details</TableCell>
                        </TableRow>
                      </TableHead>
                      <TableBody>
                        {transactions.map((txn) => {
                          const dir = getDirectionLabel(txn, selectedAccountId);
                          return (
                            <TableRow key={txn.id} hover>
                              <TableCell sx={{ fontSize: '0.85rem' }}>
                                {formatDateTime(txn.createdAt)}
                              </TableCell>
                              <TableCell sx={{ fontSize: '0.8rem', color: 'text.secondary' }}>
                                {txn.transactionReference}
                              </TableCell>
                              <TableCell>
                                <Chip label={txn.transactionType} size="small" variant="outlined" />
                              </TableCell>
                              <TableCell>{txn.description || '—'}</TableCell>
                              <TableCell align="right" sx={{ fontWeight: 700, color: dir.color }}>
                                {dir.sign}
                                {formatMoney(txn.amount, txn.currency)}
                              </TableCell>
                              <TableCell align="center">
                                <Chip
                                  label={txn.status}
                                  size="small"
                                  color={txn.status === 'SUCCESS' ? 'success' : 'default'}
                                />
                              </TableCell>
                              <TableCell align="right">
                                <Tooltip title="View transaction details">
                                  <IconButton
                                    size="small"
                                    aria-label={`View transaction ${txn.transactionReference}`}
                                    onClick={() => handleOpenTxDetails(txn.id)}
                                  >
                                    <VisibilityIcon fontSize="small" />
                                  </IconButton>
                                </Tooltip>
                              </TableCell>
                            </TableRow>
                          );
                        })}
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
            </>
          )}
        </CardContent>
      </Card>
        </>
      )}

      <Dialog open={txDetailsOpen} onClose={() => setTxDetailsOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle sx={{ fontWeight: 700, display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span>Transaction Details</span>
          {selectedTx?.status && (
            <Chip
              label={selectedTx.status}
              size="small"
              color={selectedTx.status === 'SUCCESS' ? 'success' : 'default'}
            />
          )}
        </DialogTitle>
        <DialogContent dividers>
          {txDetailsLoading && (
            <Box sx={{ display: 'flex', justifyContent: 'center', py: 4 }}>
              <CircularProgress size={26} />
            </Box>
          )}
          {!txDetailsLoading && txDetailsError && (
            <Alert severity="error">{txDetailsError}</Alert>
          )}
          {!txDetailsLoading && !txDetailsError && selectedTx && (
            <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2 }}>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Reference
                </Typography>
                <Typography variant="body2" sx={{ fontWeight: 600, wordBreak: 'break-all' }}>
                  {selectedTx.transactionReference}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Type
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 600 }}>
                  {selectedTx.transactionType}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Amount
                </Typography>
                <Typography variant="h6" sx={{ fontWeight: 700 }}>
                  {formatMoney(selectedTx.amount, selectedTx.currency)}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Timestamp
                </Typography>
                <Typography variant="body2">{formatDateTime(selectedTx.createdAt)}</Typography>
              </Box>
              <Box sx={{ gridColumn: { sm: '1 / -1' } }}>
                <Divider sx={{ my: 1 }} />
                <Typography variant="caption" color="text.secondary">
                  Description
                </Typography>
                <Typography variant="body2">{selectedTx.description || '—'}</Typography>
              </Box>
            </Box>
          )}
        </DialogContent>
        <DialogActions sx={{ px: 3, py: 2 }}>
          <Button onClick={() => setTxDetailsOpen(false)} color="inherit">
            Close
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
