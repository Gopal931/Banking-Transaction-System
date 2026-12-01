import { useEffect, useState } from 'react';
import { Box, Card, CardContent, Typography, Alert, CircularProgress, Button } from '@mui/material';
import { useNavigate } from 'react-router-dom';
import SwapHorizIcon from '@mui/icons-material/SwapHoriz';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import { getMyAccounts } from '../../services/api';

export default function CustomerTransferPage() {
  const navigate = useNavigate();
  const [accounts, setAccounts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    let isMounted = true;
    Promise.resolve()
      .then(() => {
        if (isMounted) setLoading(true);
        return getMyAccounts();
      })
      .then((list) => {
        if (isMounted) setAccounts(Array.isArray(list) ? list : []);
      })
      .catch((err) => {
        if (isMounted) setError(err?.response?.data?.message || err?.message || 'Unable to verify accounts.');
      })
      .finally(() => {
        if (isMounted) setLoading(false);
      });

    return () => {
      isMounted = false;
    };
  }, []);

  const hasActiveAccount = accounts.some((acc) => acc.status === 'ACTIVE');

  return (
    <Box sx={{ maxWidth: 900, mx: 'auto' }}>
      <Box sx={{ mb: 3 }}>
        <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
          Fund Transfer
        </Typography>
        <Typography variant="body2" color="text.secondary">
          Transfer funds from your active bank account
        </Typography>
      </Box>

      {error && (
        <Alert severity="error" sx={{ mb: 3 }}>
          {error}
        </Alert>
      )}

      <Card>
        <CardContent sx={{ p: 4, textAlign: 'center' }}>
          {loading ? (
            <CircularProgress color="primary" />
          ) : !hasActiveAccount ? (
            <>
              <SwapHorizIcon sx={{ fontSize: 52, color: 'text.disabled', mb: 1.5 }} />
              <Typography variant="h6" sx={{ fontWeight: 600, mb: 1 }}>
                Transfers Unavailable
              </Typography>
              <Typography variant="body2" color="text.secondary" sx={{ maxWidth: 500, mx: 'auto', mb: 3 }}>
                No active bank account is assigned to your profile yet. Fund transfers will become available once an administrator creates and activates an account for you.
              </Typography>
              <Button variant="outlined" startIcon={<ArrowBackIcon />} onClick={() => navigate('/customer/dashboard')}>
                Back to Dashboard
              </Button>
            </>
          ) : (
            <>
              <Alert severity="info" sx={{ mb: 3, textAlign: 'left' }}>
                You have {accounts.filter((a) => a.status === 'ACTIVE').length} active account(s). Full transfer form integration is scheduled for the banking transactions feature.
              </Alert>
              <Button variant="outlined" startIcon={<ArrowBackIcon />} onClick={() => navigate('/customer/dashboard')}>
                Back to Dashboard
              </Button>
            </>
          )}
        </CardContent>
      </Card>
    </Box>
  );
}
