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
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import SearchIcon from '@mui/icons-material/Search';
import ClearIcon from '@mui/icons-material/Clear';
import VisibilityIcon from '@mui/icons-material/Visibility';
import EditIcon from '@mui/icons-material/Edit';
import RefreshIcon from '@mui/icons-material/Refresh';
import MarkEmailReadIcon from '@mui/icons-material/MarkEmailRead';
import {
  searchCustomers,
  createCustomer,
  updateCustomer,
  sendCustomerActivationInvitation,
} from '../../services/api';
import CustomerFormDialog from '../../components/admin/CustomerFormDialog';
import CustomerDetailsDialog from '../../components/admin/CustomerDetailsDialog';

function formatDate(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleDateString();
}

function getOnlineStatusMeta(status) {
  switch (status) {
    case 'ACTIVE':
      return { label: 'Active', color: 'success' };
    case 'PENDING_ACTIVATION':
      return { label: 'Pending Activation', color: 'warning' };
    case 'LOCKED':
      return { label: 'Locked', color: 'error' };
    case 'DISABLED':
      return { label: 'Disabled', color: 'default' };
    default:
      return { label: 'Not Invited', color: 'info' };
  }
}

function isEligibleForInvitation(customer) {
  if (!customer || customer.status !== 'ACTIVE') return false;
  if (!customer.email || !customer.email.includes('@')) return false;
  return !customer.onlineBankingStatus ||
    customer.onlineBankingStatus === 'NOT_INVITED' ||
    customer.onlineBankingStatus === 'PENDING_ACTIVATION';
}

export default function AdminCustomersPage() {
  const [customers, setCustomers] = useState([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(10);

  const [searchInput, setSearchInput] = useState('');
  const [activeSearch, setActiveSearch] = useState('');

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [successMessage, setSuccessMessage] = useState('');

  const [formOpen, setFormOpen] = useState(false);
  const [formMode, setFormMode] = useState('create');
  const [editingCustomer, setEditingCustomer] = useState(null);

  const [detailsOpen, setDetailsOpen] = useState(false);
  const [selectedCustomerId, setSelectedCustomerId] = useState(null);
  const [detailsRefreshKey, setDetailsRefreshKey] = useState(0);

  const [inviteTarget, setInviteTarget] = useState(null);
  const [sendingInvite, setSendingInvite] = useState(false);
  const [inviteError, setInviteError] = useState('');

  const loadCustomers = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await searchCustomers({
        search: activeSearch,
        page,
        size: rowsPerPage,
      });
      setCustomers(Array.isArray(data?.content) ? data.content : []);
      setTotalElements(typeof data?.totalElements === 'number' ? data.totalElements : 0);
    } catch (err) {
      setError(
        err?.response?.data?.message ||
          err?.message ||
          'Failed to load customers.'
      );
      setCustomers([]);
      setTotalElements(0);
    } finally {
      setLoading(false);
    }
  }, [activeSearch, page, rowsPerPage]);

  useEffect(() => {
    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setLoading(true);
          setError('');
        }
        return searchCustomers({
          search: activeSearch,
          page,
          size: rowsPerPage,
        });
      })
      .then((data) => {
        if (isMounted) {
          setCustomers(Array.isArray(data?.content) ? data.content : []);
          setTotalElements(typeof data?.totalElements === 'number' ? data.totalElements : 0);
        }
      })
      .catch((err) => {
        if (isMounted) {
          setError(
            err?.response?.data?.message ||
              err?.message ||
              'Failed to load customers.'
          );
          setCustomers([]);
          setTotalElements(0);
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
  }, [activeSearch, page, rowsPerPage]);

  const handleSearchSubmit = (e) => {
    e.preventDefault();
    setPage(0);
    setActiveSearch(searchInput.trim());
  };

  const handleClearSearch = () => {
    setSearchInput('');
    setPage(0);
    setActiveSearch('');
  };

  const handleOpenCreate = () => {
    setFormMode('create');
    setEditingCustomer(null);
    setFormOpen(true);
  };

  const handleOpenEdit = (customer) => {
    setDetailsOpen(false);
    setFormMode('edit');
    setEditingCustomer(customer);
    setFormOpen(true);
  };

  const handleOpenDetails = (customerId) => {
    setSelectedCustomerId(customerId);
    setDetailsOpen(true);
  };

  const handleOpenInviteConfirm = (customer) => {
    setInviteError('');
    setInviteTarget(customer);
  };

  const handleConfirmSendInvite = async () => {
    if (!inviteTarget || sendingInvite) return;

    setSendingInvite(true);
    setInviteError('');
    try {
      const response = await sendCustomerActivationInvitation(inviteTarget.id);
      setInviteTarget(null);
      setSuccessMessage(
        response?.message ||
          `Activation invitation sent to ${response?.email || inviteTarget.email}.`
      );
      await loadCustomers();
      if (detailsOpen && selectedCustomerId === inviteTarget.id) {
        setDetailsRefreshKey((prev) => prev + 1);
      }
    } catch (err) {
      setInviteError(
        err?.response?.data?.message ||
          err?.message ||
          'Failed to send activation invitation.'
      );
    } finally {
      setSendingInvite(false);
    }
  };

  const handleFormSubmit = async (payload) => {
    if (formMode === 'edit' && editingCustomer) {
      const updated = await updateCustomer(editingCustomer.id, payload);
      setFormOpen(false);
      setSuccessMessage(`Customer "${updated.firstName} ${updated.lastName}" updated successfully.`);
      await loadCustomers();
    } else {
      const created = await createCustomer(payload);
      setFormOpen(false);
      setPage(0);
      setSuccessMessage(`Customer "${created.firstName} ${created.lastName}" created successfully.`);
      await loadCustomers();
    }
  };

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
            Customer Management
          </Typography>
          <Typography variant="body2" color="text.secondary">
            Register, search, inspect, update, and invite banking customers to online banking
          </Typography>
        </Box>
        <Button
          variant="contained"
          color="secondary"
          startIcon={<AddIcon />}
          onClick={handleOpenCreate}
        >
          New Customer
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
              placeholder="Search by name, email, or phone..."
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
                        onClick={handleClearSearch}
                      >
                        <ClearIcon fontSize="small" />
                      </IconButton>
                    </InputAdornment>
                  ) : null,
                },
              }}
            />
            <Button type="submit" variant="contained" color="primary" disabled={loading}>
              Search
            </Button>
            <Tooltip title="Refresh list">
              <span>
                <IconButton onClick={loadCustomers} disabled={loading} aria-label="Refresh customers">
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
                Loading customers...
              </Typography>
            </Box>
          ) : customers.length === 0 ? (
            <Box sx={{ textAlign: 'center', py: 6, px: 2 }}>
              <Typography variant="h6" sx={{ fontWeight: 600, mb: 1 }}>
                {activeSearch ? 'No matching customers found' : 'No customers registered yet'}
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 2.5 }}>
                {activeSearch
                  ? `No customers matched "${activeSearch}". Try another search or clear the filter.`
                  : 'Create the first banking customer to get started.'}
              </Typography>
              {activeSearch ? (
                <Button variant="outlined" onClick={handleClearSearch}>
                  Clear Search
                </Button>
              ) : (
                <Button variant="contained" color="secondary" startIcon={<AddIcon />} onClick={handleOpenCreate}>
                  New Customer
                </Button>
              )}
            </Box>
          ) : (
            <>
              <TableContainer>
                <Table>
                  <TableHead>
                    <TableRow sx={{ '& th': { fontWeight: 600, color: 'text.secondary' } }}>
                      <TableCell>ID</TableCell>
                      <TableCell>Name</TableCell>
                      <TableCell>Email</TableCell>
                      <TableCell>Phone</TableCell>
                      <TableCell>Profile Status</TableCell>
                      <TableCell>Online Banking</TableCell>
                      <TableCell>Created</TableCell>
                      <TableCell align="right">Actions</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {customers.map((customer) => {
                      const onlineMeta = getOnlineStatusMeta(customer.onlineBankingStatus);
                      const canInvite = isEligibleForInvitation(customer);
                      return (
                        <TableRow key={customer.id} hover>
                          <TableCell sx={{ fontWeight: 600, color: 'text.secondary' }}>
                            #{customer.id}
                          </TableCell>
                          <TableCell sx={{ fontWeight: 600 }}>
                            {customer.firstName} {customer.lastName}
                          </TableCell>
                          <TableCell>{customer.email}</TableCell>
                          <TableCell>{customer.phone}</TableCell>
                          <TableCell>
                            <Chip
                              label={customer.status}
                              size="small"
                              color={customer.status === 'ACTIVE' ? 'success' : 'default'}
                              variant="outlined"
                            />
                          </TableCell>
                          <TableCell>
                            <Chip
                              label={onlineMeta.label}
                              size="small"
                              color={onlineMeta.color}
                            />
                          </TableCell>
                          <TableCell sx={{ color: 'text.secondary', fontSize: '0.85rem' }}>
                            {formatDate(customer.createdAt)}
                          </TableCell>
                          <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                            {canInvite && (
                              <Tooltip
                                title={
                                  customer.onlineBankingStatus === 'PENDING_ACTIVATION'
                                    ? 'Resend activation invitation'
                                    : 'Send activation invitation'
                                }
                              >
                                <IconButton
                                  size="small"
                                  color="primary"
                                  aria-label={`Send activation invitation to ${customer.firstName} ${customer.lastName}`}
                                  onClick={() => handleOpenInviteConfirm(customer)}
                                  disabled={sendingInvite}
                                >
                                  <MarkEmailReadIcon fontSize="small" />
                                </IconButton>
                              </Tooltip>
                            )}
                            <Tooltip title="View details">
                              <IconButton
                                size="small"
                                aria-label={`View ${customer.firstName} ${customer.lastName}`}
                                onClick={() => handleOpenDetails(customer.id)}
                              >
                                <VisibilityIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                            <Tooltip title="Edit customer">
                              <IconButton
                                size="small"
                                aria-label={`Edit ${customer.firstName} ${customer.lastName}`}
                                onClick={() => handleOpenEdit(customer)}
                              >
                                <EditIcon fontSize="small" />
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
        </CardContent>
      </Card>

      {formOpen && (
        <CustomerFormDialog
          key={`${formMode}-${editingCustomer?.id || 'new'}`}
          open={formOpen}
          mode={formMode}
          initialCustomer={editingCustomer}
          onClose={() => setFormOpen(false)}
          onSubmit={handleFormSubmit}
        />
      )}

      <CustomerDetailsDialog
        open={detailsOpen}
        customerId={selectedCustomerId}
        refreshKey={detailsRefreshKey}
        onClose={() => setDetailsOpen(false)}
        onEdit={handleOpenEdit}
        onSendActivation={handleOpenInviteConfirm}
      />

      <Dialog
        open={Boolean(inviteTarget)}
        onClose={sendingInvite ? undefined : () => setInviteTarget(null)}
        maxWidth="xs"
        fullWidth
      >
        <DialogTitle sx={{ fontWeight: 700 }}>
          Send Activation Invitation
        </DialogTitle>
        <DialogContent dividers>
          {inviteError && (
            <Alert severity="error" sx={{ mb: 2 }} role="alert">
              {inviteError}
            </Alert>
          )}
          <Typography variant="body2" sx={{ mb: 1.5 }}>
            Send an online-banking activation email to{' '}
            <strong>
              {inviteTarget?.firstName} {inviteTarget?.lastName}
            </strong>{' '}
            at <strong>{inviteTarget?.email}</strong>?
          </Typography>
          <Typography variant="caption" color="text.secondary">
            The email will contain a single-use activation link valid for 24 hours. Any previous unused activation link for this customer will be revoked.
          </Typography>
        </DialogContent>
        <DialogActions sx={{ px: 3, py: 2 }}>
          <Button
            onClick={() => setInviteTarget(null)}
            disabled={sendingInvite}
            color="inherit"
          >
            Cancel
          </Button>
          <Button
            variant="contained"
            color="primary"
            onClick={handleConfirmSendInvite}
            disabled={sendingInvite}
            startIcon={
              sendingInvite ? <CircularProgress size={16} color="inherit" /> : <MarkEmailReadIcon />
            }
          >
            {sendingInvite ? 'Sending...' : 'Send Invitation'}
          </Button>
        </DialogActions>
      </Dialog>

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
