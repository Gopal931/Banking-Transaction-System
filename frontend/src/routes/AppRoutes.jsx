import { Routes, Route, Navigate } from 'react-router-dom';
import CustomerLayout from '../layouts/CustomerLayout';
import AdminLayout from '../layouts/AdminLayout';
import CustomerLoginPage from '../pages/auth/CustomerLoginPage';
import CustomerActivatePage from '../pages/auth/CustomerActivatePage';
import AdminLoginPage from '../pages/auth/AdminLoginPage';
import CustomerDashboard from '../pages/customer/CustomerDashboard';
import CustomerAccountsPage from '../pages/customer/CustomerAccountsPage';
import CustomerTransactionsPage from '../pages/customer/CustomerTransactionsPage';
import CustomerTransferPage from '../pages/customer/CustomerTransferPage';
import CustomerProfilePage from '../pages/customer/CustomerProfilePage';
import AdminDashboard from '../pages/admin/AdminDashboard';
import AdminCustomersPage from '../pages/admin/AdminCustomersPage';
import AdminAccountsPage from '../pages/admin/AdminAccountsPage';
import AdminTransactionsPage from '../pages/admin/AdminTransactionsPage';
import AdminFailedTransactionsPage from '../pages/admin/AdminFailedTransactionsPage';
import AdminReportsPage from '../pages/admin/AdminReportsPage';
import ProtectedAdminRoute from '../components/ProtectedAdminRoute';
import ProtectedCustomerRoute from '../components/ProtectedCustomerRoute';

/**
 * Central routing configuration for Banking Transaction Processing System.
 */
export default function AppRoutes() {
  return (
    <Routes>
      {/* Root redirects to Customer Login */}
      <Route path="/" element={<Navigate to="/customer/login" replace />} />

      {/* Authentication Routes */}
      <Route path="/customer/login" element={<CustomerLoginPage />} />
      <Route path="/customer/activate" element={<CustomerActivatePage />} />
      <Route path="/admin/login" element={<AdminLoginPage />} />

      {/* Protected Customer Portal Nested Routes */}
      <Route element={<ProtectedCustomerRoute />}>
        <Route path="/customer" element={<CustomerLayout />}>
          <Route index element={<Navigate to="/customer/dashboard" replace />} />
          <Route path="dashboard" element={<CustomerDashboard />} />
          <Route path="accounts" element={<CustomerAccountsPage />} />
          <Route path="transactions" element={<CustomerTransactionsPage />} />
          <Route path="transfer" element={<CustomerTransferPage />} />
          <Route path="profile" element={<CustomerProfilePage />} />
        </Route>
      </Route>

      {/* Protected Admin Console Nested Routes */}
      <Route element={<ProtectedAdminRoute />}>
        <Route path="/admin" element={<AdminLayout />}>
          <Route index element={<Navigate to="/admin/dashboard" replace />} />
          <Route path="dashboard" element={<AdminDashboard />} />
          <Route path="customers" element={<AdminCustomersPage />} />
          <Route path="accounts" element={<AdminAccountsPage />} />
          <Route path="transactions" element={<AdminTransactionsPage />} />
          <Route path="failed-transactions" element={<AdminFailedTransactionsPage />} />
          <Route path="reports" element={<AdminReportsPage />} />
        </Route>
      </Route>

      {/* Catch-all redirect */}
      <Route path="*" element={<Navigate to="/customer/login" replace />} />
    </Routes>
  );
}
