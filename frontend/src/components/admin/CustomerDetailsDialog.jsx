import { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
  Typography,
  Box,
  Chip,
  Divider,
  CircularProgress,
  Alert,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Paper,
} from '@mui/material';
import EditIcon from '@mui/icons-material/Edit';
import MarkEmailReadIcon from '@mui/icons-material/MarkEmailRead';
import { getCustomerById, getCustomerAccounts } from '../../services/api';

function formatDateTime(value) {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? String(value) : date.toLocaleString();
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

export default function CustomerDetailsDialog({
  open,
  customerId,
  refreshKey = 0,
  onClose,
  onEdit,
  onSendActivation,
}) {
  const [customer, setCustomer] = useState(null);
  const [accounts, setAccounts] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open || !customerId) {
      return undefined;
    }

    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) {
          setLoading(true);
          setError('');
        }
        return Promise.all([
          getCustomerById(customerId),
          getCustomerAccounts(customerId),
        ]);
      })
      .then(([customerData, accountsData]) => {
        if (isMounted) {
          setCustomer(customerData);
          setAccounts(Array.isArray(accountsData) ? accountsData : []);
        }
      })
      .catch((err) => {
        if (isMounted) {
          setError(
            err?.response?.data?.message ||
              err?.message ||
              'Failed to load customer details.'
          );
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
  }, [open, customerId, refreshKey]);

  const onlineStatusMeta = getOnlineStatusMeta(customer?.onlineBankingStatus);
  const canInvite = isEligibleForInvitation(customer);

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle sx={{ fontWeight: 700, display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 1 }}>
        <span>Customer Details</span>
        <Box sx={{ display: 'flex', gap: 1 }}>
          {customer?.status && (
            <Chip
              label={`Profile: ${customer.status}`}
              size="small"
              color={customer.status === 'ACTIVE' ? 'success' : 'default'}
              variant="outlined"
            />
          )}
          {customer && (
            <Chip
              label={`Online: ${onlineStatusMeta.label}`}
              size="small"
              color={onlineStatusMeta.color}
            />
          )}
        </Box>
      </DialogTitle>

      <DialogContent dividers>
        {loading && (
          <Box sx={{ display: 'flex', justifyContent: 'center', alignItems: 'center', py: 5, gap: 2 }}>
            <CircularProgress size={26} color="secondary" />
            <Typography variant="body2" color="text.secondary">
              Loading customer profile...
            </Typography>
          </Box>
        )}

        {!loading && error && (
          <Alert severity="error">{error}</Alert>
        )}

        {!loading && !error && customer && (
          <Box>
            <Box
              sx={{
                display: 'grid',
                gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' },
                gap: 2,
                mb: 3,
              }}
            >
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Customer ID
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 600 }}>
                  #{customer.id}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Full Name
                </Typography>
                <Typography variant="body1" sx={{ fontWeight: 600 }}>
                  {customer.firstName} {customer.lastName}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Email Address
                </Typography>
                <Typography variant="body1">{customer.email}</Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Phone Number
                </Typography>
                <Typography variant="body1">{customer.phone}</Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Online Banking Status
                </Typography>
                <Typography variant="body2" sx={{ fontWeight: 600 }}>
                  {onlineStatusMeta.label}
                </Typography>
              </Box>
              <Box>
                <Typography variant="caption" color="text.secondary">
                  Created At / Updated At
                </Typography>
                <Typography variant="body2">
                  {formatDateTime(customer.createdAt)} / {formatDateTime(customer.updatedAt)}
                </Typography>
              </Box>
            </Box>

            <Divider sx={{ my: 2 }} />

            <Typography variant="subtitle1" sx={{ fontWeight: 600, mb: 1.5 }}>
              Linked Bank Accounts ({accounts.length})
            </Typography>

            {accounts.length === 0 ? (
              <Alert severity="info">
                No bank accounts have been allocated to this customer yet.
              </Alert>
            ) : (
              <TableContainer component={Paper} variant="outlined">
                <Table size="small">
                  <TableHead>
                    <TableRow sx={{ '& th': { fontWeight: 600 } }}>
                      <TableCell>Account Number</TableCell>
                      <TableCell>Type</TableCell>
                      <TableCell>Currency</TableCell>
                      <TableCell align="right">Balance</TableCell>
                      <TableCell>Status</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {accounts.map((acc) => (
                      <TableRow key={acc.id}>
                        <TableCell sx={{ fontWeight: 600 }}>{acc.accountNumber}</TableCell>
                        <TableCell>{acc.accountType}</TableCell>
                        <TableCell>{acc.currency}</TableCell>
                        <TableCell align="right" sx={{ fontWeight: 600 }}>
                          {Number(acc.balance ?? 0).toFixed(2)}
                        </TableCell>
                        <TableCell>
                          <Chip
                            label={acc.status}
                            size="small"
                            color={acc.status === 'ACTIVE' ? 'success' : 'default'}
                          />
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            )}
          </Box>
        )}
      </DialogContent>

      <DialogActions sx={{ px: 3, py: 2 }}>
        <Button onClick={onClose} color="inherit">
          Close
        </Button>
        {customer && canInvite && onSendActivation && (
          <Button
            variant="outlined"
            color="primary"
            startIcon={<MarkEmailReadIcon />}
            onClick={() => onSendActivation(customer)}
          >
            {customer.onlineBankingStatus === 'PENDING_ACTIVATION'
              ? 'Resend Activation Email'
              : 'Send Activation Invitation'}
          </Button>
        )}
        {customer && onEdit && (
          <Button
            variant="contained"
            color="secondary"
            startIcon={<EditIcon />}
            onClick={() => onEdit(customer)}
          >
            Edit Customer
          </Button>
        )}
      </DialogActions>
    </Dialog>
  );
}
