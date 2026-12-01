import {
  Box,
  Card,
  CardContent,
  Typography,
  LinearProgress,
  Tooltip,
  Chip,
  Divider,
} from '@mui/material';

const TYPE_COLORS = {
  CHECKING: '#0f3a68',
  SAVINGS: '#00838f',
  MONEY_MARKET: '#2e7d32',
  CERTIFICATE_OF_DEPOSIT: '#6a1b9a',
};

const STATUS_COLORS = {
  ACTIVE: '#2e7d32',
  FROZEN: '#ed6c02',
  DORMANT: '#0288d1',
  CLOSED: '#d32f2f',
};

function formatMoney(amount, currency = 'USD') {
  const numeric = Number(amount ?? 0);
  if (Number.isNaN(numeric)) return `${currency} 0.00`;
  try {
    return new Intl.NumberFormat('en-US', { style: 'currency', currency }).format(numeric);
  } catch {
    return `${currency} ${numeric.toFixed(2)}`;
  }
}

function formatShortDate(isoDate) {
  if (!isoDate) return '';
  const parts = String(isoDate).split('-');
  if (parts.length === 3) {
    return `${parts[1]}/${parts[2]}`;
  }
  return String(isoDate);
}

export function TransactionTrendChart({ trends = [], startDate, endDate }) {
  const maxVal = trends.reduce((acc, pt) => {
    const dayMax = Math.max(
      Number(pt.depositAmount || 0),
      Number(pt.withdrawalAmount || 0),
      Number(pt.transferAmount || 0)
    );
    return Math.max(acc, dayMax);
  }, 0);

  const safeMax = maxVal > 0 ? maxVal : 1;
  const chartHeight = 190;
  const displayPoints = trends.slice(-14);

  return (
    <Card sx={{ height: '100%' }}>
      <CardContent sx={{ p: 3 }}>
        <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: 1, mb: 2 }}>
          <Box>
            <Typography variant="h6" sx={{ fontWeight: 600 }}>
              Transaction Flow Trends
            </Typography>
            <Typography variant="caption" color="text.secondary">
              Successful daily volume ({startDate || '—'} to {endDate || '—'})
            </Typography>
          </Box>
          <Box sx={{ display: 'flex', gap: 1.5, flexWrap: 'wrap' }}>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5 }}>
              <Box sx={{ width: 10, height: 10, borderRadius: '2px', bgcolor: '#2e7d32' }} />
              <Typography variant="caption">Deposits</Typography>
            </Box>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5 }}>
              <Box sx={{ width: 10, height: 10, borderRadius: '2px', bgcolor: '#ed6c02' }} />
              <Typography variant="caption">Withdrawals</Typography>
            </Box>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5 }}>
              <Box sx={{ width: 10, height: 10, borderRadius: '2px', bgcolor: '#1976d2' }} />
              <Typography variant="caption">Transfers</Typography>
            </Box>
          </Box>
        </Box>

        <Divider sx={{ mb: 2 }} />

        {displayPoints.length === 0 ? (
          <Box sx={{ py: 6, textAlign: 'center' }}>
            <Typography variant="body2" color="text.secondary">
              No transaction activity in the selected trend window.
            </Typography>
          </Box>
        ) : (
          <Box sx={{ width: '100%', overflowX: 'auto' }}>
            <Box
              component="svg"
              viewBox={`0 0 ${Math.max(displayPoints.length * 46, 320)} ${chartHeight + 36}`}
              sx={{ width: '100%', minWidth: Math.max(displayPoints.length * 36, 280), height: 230, display: 'block' }}
            >
              {[0.25, 0.5, 0.75, 1].map((ratio) => {
                const y = chartHeight - ratio * (chartHeight - 16);
                return (
                  <line
                    key={ratio}
                    x1="0"
                    x2={Math.max(displayPoints.length * 46, 320)}
                    y1={y}
                    y2={y}
                    stroke="#e2e8f0"
                    strokeDasharray="3 3"
                  />
                );
              })}

              {displayPoints.map((pt, idx) => {
                const groupX = idx * 46 + 10;
                const dep = Number(pt.depositAmount || 0);
                const wd = Number(pt.withdrawalAmount || 0);
                const xfer = Number(pt.transferAmount || 0);
                const bars = [
                  { val: dep, color: '#2e7d32', label: 'Deposits' },
                  { val: wd, color: '#ed6c02', label: 'Withdrawals' },
                  { val: xfer, color: '#1976d2', label: 'Transfers' },
                ];
                return (
                  <g key={pt.date || idx}>
                    {bars.map((b, bIdx) => {
                      const h = Math.max((b.val / safeMax) * (chartHeight - 20), b.val > 0 ? 4 : 0);
                      const y = chartHeight - h;
                      return (
                        <Tooltip
                          key={b.label}
                          title={`${pt.date}: ${b.label} ${formatMoney(b.val)} (${pt.totalCount} txns)`}
                          arrow
                        >
                          <rect
                            x={groupX + bIdx * 10}
                            y={y}
                            width="8"
                            height={h}
                            rx="2"
                            fill={b.color}
                          />
                        </Tooltip>
                      );
                    })}
                    <text
                      x={groupX + 14}
                      y={chartHeight + 18}
                      textAnchor="middle"
                      fontSize="10"
                      fill="#64748b"
                    >
                      {formatShortDate(pt.date)}
                    </text>
                  </g>
                );
              })}
            </Box>
          </Box>
        )}
      </CardContent>
    </Card>
  );
}

export function GrowthTrendChart({ trends = [], startDate, endDate }) {
  const maxVal = trends.reduce(
    (acc, pt) => Math.max(acc, Number(pt.newCustomers || 0), Number(pt.newAccounts || 0)),
    0
  );
  const safeMax = maxVal > 0 ? maxVal : 1;
  const chartHeight = 190;
  const displayPoints = trends.slice(-14);

  return (
    <Card sx={{ height: '100%' }}>
      <CardContent sx={{ p: 3 }}>
        <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', flexWrap: 'wrap', gap: 1, mb: 2 }}>
          <Box>
            <Typography variant="h6" sx={{ fontWeight: 600 }}>
              Customer & Account Growth
            </Typography>
            <Typography variant="caption" color="text.secondary">
              New registrations ({startDate || '—'} to {endDate || '—'})
            </Typography>
          </Box>
          <Box sx={{ display: 'flex', gap: 1.5 }}>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5 }}>
              <Box sx={{ width: 10, height: 10, borderRadius: '2px', bgcolor: '#0f3a68' }} />
              <Typography variant="caption">Customers</Typography>
            </Box>
            <Box sx={{ display: 'flex', alignItems: 'center', gap: 0.5 }}>
              <Box sx={{ width: 10, height: 10, borderRadius: '2px', bgcolor: '#00838f' }} />
              <Typography variant="caption">Accounts</Typography>
            </Box>
          </Box>
        </Box>

        <Divider sx={{ mb: 2 }} />

        {displayPoints.length === 0 ? (
          <Box sx={{ py: 6, textAlign: 'center' }}>
            <Typography variant="body2" color="text.secondary">
              No new customer or account registrations in this window.
            </Typography>
          </Box>
        ) : (
          <Box sx={{ width: '100%', overflowX: 'auto' }}>
            <Box
              component="svg"
              viewBox={`0 0 ${Math.max(displayPoints.length * 40, 280)} ${chartHeight + 36}`}
              sx={{ width: '100%', minWidth: Math.max(displayPoints.length * 32, 260), height: 230, display: 'block' }}
            >
              {[0.25, 0.5, 0.75, 1].map((ratio) => {
                const y = chartHeight - ratio * (chartHeight - 16);
                return (
                  <line
                    key={ratio}
                    x1="0"
                    x2={Math.max(displayPoints.length * 40, 280)}
                    y1={y}
                    y2={y}
                    stroke="#e2e8f0"
                    strokeDasharray="3 3"
                  />
                );
              })}

              {displayPoints.map((pt, idx) => {
                const groupX = idx * 40 + 10;
                const cust = Number(pt.newCustomers || 0);
                const acct = Number(pt.newAccounts || 0);
                const bars = [
                  { val: cust, color: '#0f3a68', label: 'New Customers' },
                  { val: acct, color: '#00838f', label: 'New Accounts' },
                ];
                return (
                  <g key={pt.date || idx}>
                    {bars.map((b, bIdx) => {
                      const h = Math.max((b.val / safeMax) * (chartHeight - 20), b.val > 0 ? 4 : 0);
                      const y = chartHeight - h;
                      return (
                        <Tooltip key={b.label} title={`${pt.date}: ${b.label} (${b.val})`} arrow>
                          <rect
                            x={groupX + bIdx * 12}
                            y={y}
                            width="10"
                            height={h}
                            rx="2"
                            fill={b.color}
                          />
                        </Tooltip>
                      );
                    })}
                    <text
                      x={groupX + 11}
                      y={chartHeight + 18}
                      textAnchor="middle"
                      fontSize="10"
                      fill="#64748b"
                    >
                      {formatShortDate(pt.date)}
                    </text>
                  </g>
                );
              })}
            </Box>
          </Box>
        )}
      </CardContent>
    </Card>
  );
}

export function DistributionBreakdownCard({ title, subtitle, items = [], mode = 'type' }) {
  const totalCount = items.reduce((sum, item) => sum + Number(item.count || 0), 0);
  const palette = mode === 'type' ? TYPE_COLORS : STATUS_COLORS;

  return (
    <Card sx={{ height: '100%' }}>
      <CardContent sx={{ p: 3 }}>
        <Typography variant="h6" sx={{ fontWeight: 600 }}>
          {title}
        </Typography>
        <Typography variant="caption" color="text.secondary">
          {subtitle}
        </Typography>
        <Divider sx={{ my: 2 }} />

        {items.length === 0 || totalCount === 0 ? (
          <Typography variant="body2" color="text.secondary" sx={{ py: 3, textAlign: 'center' }}>
            No accounts available.
          </Typography>
        ) : (
          <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
            {items.map((item) => {
              const pct = Math.round((Number(item.count || 0) / totalCount) * 100);
              const color = palette[item.label] || '#475569';
              return (
                <Box key={item.label}>
                  <Box sx={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', mb: 0.5, gap: 1 }}>
                    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                      <Chip
                        label={item.label}
                        size="small"
                        sx={{
                          bgcolor: `${color}18`,
                          color,
                          fontWeight: 600,
                          height: 22,
                        }}
                      />
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>
                        {item.count} ({pct}%)
                      </Typography>
                    </Box>
                    <Typography variant="caption" color="text.secondary" sx={{ fontWeight: 600 }}>
                      {formatMoney(item.totalBalance)}
                    </Typography>
                  </Box>
                  <LinearProgress
                    variant="determinate"
                    value={pct}
                    sx={{
                      height: 8,
                      borderRadius: 4,
                      bgcolor: '#e2e8f0',
                      '& .MuiLinearProgress-bar': {
                        bgcolor: color,
                        borderRadius: 4,
                      },
                    }}
                  />
                </Box>
              );
            })}
          </Box>
        )}
      </CardContent>
    </Card>
  );
}
