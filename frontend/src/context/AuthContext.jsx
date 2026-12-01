import { useState, useEffect, useCallback, useMemo } from 'react';
import { AuthContext } from './authContextInstance';
import {
  adminLogin as adminLoginRequest,
  customerLogin as customerLoginRequest,
  getCurrentUser,
  logoutSession,
  getStoredToken,
  setStoredToken,
  clearStoredToken,
} from '../services/api';

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [authLoading, setAuthLoading] = useState(() => Boolean(getStoredToken()));

  const refreshUser = useCallback(async () => {
    const token = getStoredToken();
    if (!token) {
      setUser(null);
      setAuthLoading(false);
      return null;
    }

    try {
      const currentUser = await getCurrentUser();
      setUser(currentUser);
      return currentUser;
    } catch {
      clearStoredToken();
      setUser(null);
      return null;
    } finally {
      setAuthLoading(false);
    }
  }, []);

  useEffect(() => {
    const token = getStoredToken();
    if (!token) {
      return undefined;
    }

    let isMounted = true;
    getCurrentUser()
      .then((currentUser) => {
        if (isMounted) {
          setUser(currentUser);
        }
      })
      .catch(() => {
        clearStoredToken();
        if (isMounted) {
          setUser(null);
        }
      })
      .finally(() => {
        if (isMounted) {
          setAuthLoading(false);
        }
      });

    return () => {
      isMounted = false;
    };
  }, []);

  useEffect(() => {
    const handleUnauthorized = () => {
      clearStoredToken();
      setUser(null);
      setAuthLoading(false);
    };

    window.addEventListener('auth:unauthorized', handleUnauthorized);
    return () => window.removeEventListener('auth:unauthorized', handleUnauthorized);
  }, []);

  const loginAdmin = useCallback(async (email, password) => {
    const authResponse = await adminLoginRequest({ email, password });
    if (!authResponse?.accessToken) {
      throw new Error('Authentication response did not include an access token.');
    }

    setStoredToken(authResponse.accessToken);

    try {
      const currentUser = await getCurrentUser();
      if (currentUser?.role !== 'ADMIN') {
        clearStoredToken();
        setUser(null);
        throw new Error('Administrator privileges are required.');
      }
      setUser(currentUser);
      return currentUser;
    } catch (error) {
      clearStoredToken();
      setUser(null);
      throw error;
    }
  }, []);

  const loginCustomer = useCallback(async (email, password) => {
    const authResponse = await customerLoginRequest({ email, password });
    if (!authResponse?.accessToken) {
      throw new Error('Authentication response did not include an access token.');
    }

    setStoredToken(authResponse.accessToken);

    try {
      const currentUser = await getCurrentUser();
      if (currentUser?.role !== 'CUSTOMER') {
        clearStoredToken();
        setUser(null);
        throw new Error('Customer credentials are required.');
      }
      setUser(currentUser);
      return currentUser;
    } catch (error) {
      clearStoredToken();
      setUser(null);
      throw error;
    }
  }, []);

  const logout = useCallback(async () => {
    try {
      if (getStoredToken()) {
        await logoutSession();
      }
    } catch {
      // Clear local session even if token was already expired or revoked
    } finally {
      clearStoredToken();
      setUser(null);
      setAuthLoading(false);
    }
  }, []);

  const value = useMemo(
    () => ({
      user,
      authLoading,
      isAuthenticated: Boolean(user),
      isAdmin: user?.role === 'ADMIN',
      isCustomer: user?.role === 'CUSTOMER',
      loginAdmin,
      loginCustomer,
      logout,
      refreshUser,
    }),
    [user, authLoading, loginAdmin, loginCustomer, logout, refreshUser]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
