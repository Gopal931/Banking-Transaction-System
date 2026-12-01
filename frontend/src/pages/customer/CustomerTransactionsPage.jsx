import { useEffect, useState } from 'react';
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
} from '@mui/material';
import { useNavigate } from 'react-router-dom';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLong';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import { getMyAccounts, getAccountTransactions } from '../../services/api';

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

export default function CustomerTransactionsPage() {
  const navigate = useNavigate();
  const [accounts, setAccounts] = useState([]);
  const [selectedAccountId, setSelectedAccountId] = useState('');
  const [transactions, setTransactions] = useState([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(10);
  const [loadingAccounts, setLoadingAccounts] = useState(true);
  const [loadingTx, setLoadingTx] = useState(false);
  const [error, setError] = useState('');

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
        if (safeList.length > 0 && safeList[0]?.id) {
          setSelectedAccountId(String(safeList[0].id));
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
  }, []);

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
        return getAccountTransactions(selectedAccountId, { page, size: rowsPerPage });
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
  }, [selectedAccountId, page, rowsPerPage]);

  return (
    <Box sx={{ maxWidth: 1100, mx: 'auto' }}>
      <Box sx={{ mb: 3 }}>
        <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
          Transactions
        </Typography>
        <Typography variant="body2" color="text.secondary">
          View transaction history for your assigned bank accounts
        </Typography>
      </Box>

      {error && (
        <Alert severity="error" sx={{ mb: 3 }} role="alert">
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
              <Box sx={{ mb: 3, maxWidth: 340 }}>
                <FormControl fullWidth size="small">
                  <InputLabel id="tx-account-select-label">Account</InputLabel>
                  <Select
                    labelId="tx-account-select-label"
                    value={selectedAccountId}
                    label="Account"
                    onChange={(e) => {
                      setSelectedAccountId(e.target.value);
                      setPage(0);
                    }}
                  >
                    {accounts.map((acc) => (
                      <MenuItem key={acc.id} value={String(acc.id)}>
                        {acc.accountType} ({acc.accountNumber})
                      </MenuItem>
                    ))}
                  </Select>
                </FormControl>
              </Box>

              {loadingTx ? (
                <Box sx={{ display: 'flex', justifyContent: 'center', py: 5 }}>
                  <CircularProgress color="primary" />
                </Box>
              ) : transactions.length === 0 ? (
                <Alert severity="info">
                  No transactions have been recorded for this account yet.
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
                        </TableRow>
                      </TableHead>
                      <TableBody>
                        {transactions.map((txn) => (
                          <TableRow key={txn.id} hover>
                            <TableCell sx={{ fontSize: '0.85rem' }}>{formatDateTime(txn.createdAt)}</TableCell>
                            <TableCell sx={{ fontSize: '0.8rem', color: 'text.secondary' }}>
                              {txn.transactionReference}
                            </TableCell>
                            <TableCell>
                              <Chip label={txn.transactionType} size="small" variant="outlined" />
                            </TableCell>
                            <TableCell>{txn.description || '—'}</TableCell>
                            <TableCell align="right" sx={{ fontWeight: 600 }}>
                              {formatMoney(txn.amount, txn.currency)}
                            </TableCell>
                            <TableCell align="center">
                              <Chip
                                label={txn.status}
                                size="small"
                                color={txn.status === 'SUCCESS' ? 'success' : 'default'}
                              />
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
            </>
          )}
        </CardContent>
      </Card>
    </Box>
  );
}
