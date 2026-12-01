import { Box, Card, CardContent, Typography, Divider, Chip } from '@mui/material';
import PersonIcon from '@mui/icons-material/Person';
import { useAuth } from '../../hooks';

export default function CustomerProfilePage() {
  const { user } = useAuth();

  return (
    <Box sx={{ maxWidth: 800, mx: 'auto' }}>
      <Box sx={{ mb: 3 }}>
        <Typography variant="h4" sx={{ fontWeight: 700, color: 'text.primary' }}>
          My Profile
        </Typography>
        <Typography variant="body2" color="text.secondary">
          Authenticated customer identity and online banking status
        </Typography>
      </Box>

      <Card>
        <CardContent sx={{ p: 3 }}>
          <Box sx={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', mb: 2 }}>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
              <PersonIcon color="primary" />
              <Typography variant="h6" sx={{ fontWeight: 600 }}>
                {user ? `${user.firstName || ''} ${user.lastName || ''}`.trim() || user.email : 'Customer'}
              </Typography>
            </Box>
            <Chip label={user?.role || 'CUSTOMER'} size="small" color="primary" />
          </Box>
          <Divider sx={{ mb: 2.5 }} />

          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' }, gap: 2.5 }}>
            <Box>
              <Typography variant="caption" color="text.secondary">
                Customer ID
              </Typography>
              <Typography variant="body1" sx={{ fontWeight: 600 }}>
                {user?.customerId ? `#${user.customerId}` : '—'}
              </Typography>
            </Box>
            <Box>
              <Typography variant="caption" color="text.secondary">
                Email Address
              </Typography>
              <Typography variant="body1">{user?.email || '—'}</Typography>
            </Box>
            <Box>
              <Typography variant="caption" color="text.secondary">
                First Name
              </Typography>
              <Typography variant="body1">{user?.firstName || '—'}</Typography>
            </Box>
            <Box>
              <Typography variant="caption" color="text.secondary">
                Last Name
              </Typography>
              <Typography variant="body1">{user?.lastName || '—'}</Typography>
            </Box>
            <Box>
              <Typography variant="caption" color="text.secondary">
                Assigned Bank Accounts
              </Typography>
              <Typography variant="body1" sx={{ fontWeight: 600 }}>
                {typeof user?.accountCount === 'number' ? user.accountCount : 0}
              </Typography>
            </Box>
          </Box>
        </CardContent>
      </Card>
    </Box>
  );
}
