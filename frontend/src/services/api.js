import axios from 'axios';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080';
const AUTH_TOKEN_KEY = 'banking_access_token';
const PUBLIC_AUTH_PATHS = [
  '/api/auth/admin/login',
  '/api/auth/customer/login',
  '/api/auth/activate',
  '/api/auth/activation/validate',
];

export const getStoredToken = () => {
  try {
    return window.localStorage.getItem(AUTH_TOKEN_KEY);
  } catch {
    return null;
  }
};

export const setStoredToken = (token) => {
  try {
    if (token) {
      window.localStorage.setItem(AUTH_TOKEN_KEY, token);
    }
  } catch {
    // Ignore storage errors in restricted environments
  }
};

export const clearStoredToken = () => {
  try {
    window.localStorage.removeItem(AUTH_TOKEN_KEY);
  } catch {
    // Ignore storage errors in restricted environments
  }
};

/**
 * Central Axios instance for the Banking Transaction Processing System frontend.
 * Configured via VITE_API_BASE_URL (default: http://localhost:8080).
 */
const api = axios.create({
  baseURL: API_BASE_URL,
  timeout: 10000,
  headers: {
    'Content-Type': 'application/json',
  },
});

api.interceptors.request.use(
  (config) => {
    const token = getStoredToken();
    if (token) {
      config.headers = config.headers || {};
      config.headers.Authorization = `Bearer ${token}`;
    }
    return config;
  },
  (error) => Promise.reject(error)
);

api.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error?.response?.status;
    const requestUrl = error?.config?.url || '';
    const isPublicAuthRequest = PUBLIC_AUTH_PATHS.some((path) => requestUrl.includes(path));

    if (status === 401 && !isPublicAuthRequest) {
      clearStoredToken();
      window.dispatchEvent(new Event('auth:unauthorized'));
    }

    return Promise.reject(error);
  }
);

/**
 * Health check helper calling GET /api/health.
 */
export const getHealthStatus = async () => {
  const response = await api.get('/api/health');
  return response.data;
};

/**
 * Authenticate an administrator via POST /api/auth/admin/login.
 */
export const adminLogin = async ({ email, password }) => {
  const response = await api.post('/api/auth/admin/login', { email, password });
  return response.data;
};

/**
 * Authenticate a customer via POST /api/auth/customer/login.
 */
export const customerLogin = async ({ email, password }) => {
  const response = await api.post('/api/auth/customer/login', { email, password });
  return response.data;
};

/**
 * Retrieve the currently authenticated user profile via GET /api/auth/me.
 */
export const getCurrentUser = async () => {
  const response = await api.get('/api/auth/me');
  return response.data;
};

/**
 * Revoke the active JWT via POST /api/auth/logout.
 */
export const logoutSession = async () => {
  const response = await api.post('/api/auth/logout');
  return response.data;
};

/**
 * Search and paginate customers (Admin) via GET /api/customers/search.
 */
export const searchCustomers = async ({ search = '', page = 0, size = 10 } = {}) => {
  const params = { page, size };
  if (search && search.trim()) {
    params.search = search.trim();
  }
  const response = await api.get('/api/customers/search', { params });
  return response.data;
};

/**
 * Retrieve customer details by ID via GET /api/customers/{id}.
 */
export const getCustomerById = async (id) => {
  const response = await api.get(`/api/customers/${id}`);
  return response.data;
};

/**
 * Create a new customer (Admin) via POST /api/customers.
 */
export const createCustomer = async (payload) => {
  const response = await api.post('/api/customers', payload);
  return response.data;
};

/**
 * Update an existing customer (Admin) via PUT /api/customers/{id}.
 */
export const updateCustomer = async (id, payload) => {
  const response = await api.put(`/api/customers/${id}`, payload);
  return response.data;
};

/**
 * Retrieve accounts belonging to a customer via GET /api/customers/{customerId}/accounts.
 */
export const getCustomerAccounts = async (customerId) => {
  const response = await api.get(`/api/customers/${customerId}/accounts`);
  return response.data;
};

/**
 * Send or resend an online-banking activation email invitation via
 * POST /api/admin/customers/{customerId}/activation.
 */
export const sendCustomerActivationInvitation = async (customerId) => {
  const response = await api.post(`/api/admin/customers/${customerId}/activation`, null, {
    timeout: 20000,
  });
  return response.data;
};

/**
 * Validate a customer activation token via GET /api/auth/activation/validate.
 */
export const validateActivationToken = async (token) => {
  const response = await api.get('/api/auth/activation/validate', {
    params: { token },
  });
  return response.data;
};

/**
 * Complete customer activation and set password via POST /api/auth/activate.
 */
export const activateCustomerAccount = async ({ token, password }) => {
  const response = await api.post('/api/auth/activate', { token, password });
  return response.data;
};

/**
 * Retrieve the authenticated customer's own bank accounts via
 * GET /api/customers/me/accounts (ownership derived from JWT principal).
 */
export const getMyAccounts = async () => {
  const response = await api.get('/api/customers/me/accounts');
  return response.data;
};

/**
 * Retrieve paginated transactions for an owned account via
 * GET /api/accounts/{accountId}/transactions.
 */
export const getAccountTransactions = async (
  accountId,
  { page = 0, size = 10, transactionType = '', startDate = '', endDate = '' } = {}
) => {
  const params = { page, size };
  if (transactionType) params.transactionType = transactionType;
  if (startDate) params.startDate = startDate;
  if (endDate) params.endDate = endDate;
  const response = await api.get(`/api/accounts/${accountId}/transactions`, { params });
  return response.data;
};

/**
 * Retrieve a single owned transaction by ID via GET /api/transactions/{id}.
 */
export const getTransactionById = async (id) => {
  const response = await api.get(`/api/transactions/${id}`);
  return response.data;
};

/**
 * Deposit funds into an owned active account via POST /api/transactions/deposit.
 */
export const depositFunds = async ({ accountId, amount, description }, idempotencyKey) => {
  const headers = idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {};
  const response = await api.post(
    '/api/transactions/deposit',
    { accountId, amount, description },
    { headers }
  );
  return response.data;
};

/**
 * Withdraw funds from an owned active account via POST /api/transactions/withdraw.
 */
export const withdrawFunds = async ({ accountId, amount, description }, idempotencyKey) => {
  const headers = idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {};
  const response = await api.post(
    '/api/transactions/withdraw',
    { accountId, amount, description },
    { headers }
  );
  return response.data;
};

/**
 * Transfer funds between active accounts via POST /api/transactions/transfer.
 */
export const transferFunds = async (
  { sourceAccountId, targetAccountId, amount, description },
  idempotencyKey
) => {
  const headers = idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {};
  const response = await api.post(
    '/api/transactions/transfer',
    { sourceAccountId, targetAccountId, amount, description },
    { headers }
  );
  return response.data;
};

/**
 * Retrieve admin dashboard banking analytics via GET /api/admin/dashboard/analytics.
 */
export const getAdminDashboardAnalytics = async ({ startDate = '', endDate = '' } = {}) => {
  const params = {};
  if (startDate) params.startDate = startDate;
  if (endDate) params.endDate = endDate;
  const response = await api.get('/api/admin/dashboard/analytics', { params });
  return response.data;
};

/**
 * Report 1: Top 10 accounts by completed transaction volume via GET /api/admin/reports/top-accounts.
 */
export const getTopAccountsReport = async () => {
  const response = await api.get('/api/admin/reports/top-accounts');
  return response.data;
};

/**
 * Report 2: Deduplicated failed transactions grouped by reason via GET /api/admin/reports/failed-by-reason.
 */
export const getFailedByReasonReport = async () => {
  const response = await api.get('/api/admin/reports/failed-by-reason');
  return response.data;
};

/**
 * Report 3: Daily completed transaction amount by type via GET /api/admin/reports/daily-by-type.
 */
export const getDailyByTypeReport = async ({ startDate = '', endDate = '' } = {}) => {
  const params = {};
  if (startDate) params.startDate = startDate;
  if (endDate) params.endDate = endDate;
  const response = await api.get('/api/admin/reports/daily-by-type', { params });
  return response.data;
};

/**
 * Report 4: Accounts exceeding minTransactions via GET /api/admin/reports/high-activity-accounts.
 */
export const getHighActivityAccountsReport = async ({ minTransactions = 5 } = {}) => {
  const response = await api.get('/api/admin/reports/high-activity-accounts', {
    params: { minTransactions },
  });
  return response.data;
};

/**
 * Report 5: Complete transaction history for a customer via GET /api/admin/reports/customer-history/{customerId}.
 */
export const getCustomerHistoryReport = async (customerId, { startDate = '', endDate = '' } = {}) => {
  const params = {};
  if (startDate) params.startDate = startDate;
  if (endDate) params.endDate = endDate;
  const response = await api.get(`/api/admin/reports/customer-history/${customerId}`, { params });
  return response.data;
};

/**
 * Search and paginate all transactions (Admin) via GET /api/transactions.
 */
export const searchAdminTransactions = async ({
  search = '',
  transactionType = '',
  status = '',
  startDate = '',
  endDate = '',
  page = 0,
  size = 10,
  sortBy = 'createdAt',
  sortDir = 'desc',
} = {}) => {
  const params = { page, size, sortBy, sortDir };
  if (search && search.trim()) params.search = search.trim();
  if (transactionType) params.transactionType = transactionType;
  if (status) params.status = status;
  if (startDate) params.startDate = startDate;
  if (endDate) params.endDate = endDate;
  const response = await api.get('/api/transactions', { params });
  return response.data;
};

/**
 * Search and paginate all accounts (Admin) via GET /api/accounts.
 */
export const searchAccounts = async ({
  search = '',
  accountType = '',
  status = '',
  page = 0,
  size = 10,
} = {}) => {
  const params = { page, size };
  if (search && search.trim()) params.search = search.trim();
  if (accountType) params.accountType = accountType;
  if (status) params.status = status;
  const response = await api.get('/api/accounts', { params });
  return response.data;
};

/**
 * Create a new bank account (Admin) via POST /api/accounts.
 */
export const createAccount = async (payload) => {
  const response = await api.post('/api/accounts', payload);
  return response.data;
};

/**
 * Retrieve account details by ID via GET /api/accounts/{id}.
 */
export const getAccountById = async (id) => {
  const response = await api.get(`/api/accounts/${id}`);
  return response.data;
};

/**
 * Update account status (Admin) via PATCH /api/accounts/{id}/status.
 */
export const updateAccountStatus = async (id, status) => {
  const response = await api.patch(`/api/accounts/${id}/status`, { status });
  return response.data;
};

/**
 * Search and paginate recorded failed transactions (Admin) via GET /api/admin/failed-transactions.
 */
export const getAdminFailedTransactions = async ({
  search = '',
  transactionType = '',
  errorCode = '',
  page = 0,
  size = 20,
} = {}) => {
  const params = { page, size };
  if (search && search.trim()) params.search = search.trim();
  if (transactionType) params.transactionType = transactionType;
  if (errorCode) params.errorCode = errorCode;
  const response = await api.get('/api/admin/failed-transactions', { params });
  return response.data;
};

/**
 * Paginate the logged-in customer's recorded failed transaction attempts via
 * GET /api/customers/me/failed-transactions.
 */
export const getMyFailedTransactions = async ({
  transactionType = '',
  page = 0,
  size = 10,
} = {}) => {
  const params = { page, size };
  if (transactionType) params.transactionType = transactionType;
  const response = await api.get('/api/customers/me/failed-transactions', { params });
  return response.data;
};

export default api;
