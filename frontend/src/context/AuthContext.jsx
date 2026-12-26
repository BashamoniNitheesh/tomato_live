import React, { createContext, useContext, useEffect, useState } from 'react';
import { authApi } from '../services/api';

const AuthContext = createContext(null);

const TOKEN_KEY = 'tomato_live_token';
const USER_KEY = 'tomato_live_user';

export function AuthProvider({ children }) {
  const [token, setToken] = useState(() => localStorage.getItem(TOKEN_KEY) || '');
  const [user, setUser] = useState(() => {
    try {
      const raw = localStorage.getItem(USER_KEY);
      return raw ? JSON.parse(raw) : null;
    } catch {
      return null;
    }
  });
  const [checking, setChecking] = useState(Boolean(localStorage.getItem(TOKEN_KEY)));

  useEffect(() => {
    let active = true;
    if (!token) {
      setChecking(false);
      return;
    }
    authApi
      .me()
      .then((me) => {
        if (!active) return;
        const nextUser = { ...me, token };
        setUser(nextUser);
        localStorage.setItem(USER_KEY, JSON.stringify(nextUser));
      })
      .catch(() => {
        if (!active) return;
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(USER_KEY);
        setToken('');
        setUser(null);
      })
      .finally(() => {
        if (active) setChecking(false);
      });
    return () => {
      active = false;
    };
  }, [token]);

  const persistSession = (authResp) => {
    localStorage.setItem(TOKEN_KEY, authResp.token);
    localStorage.setItem(USER_KEY, JSON.stringify(authResp));
    setToken(authResp.token);
    setUser(authResp);
    return authResp;
  };

  const login = async (credentials) => {
    const resp = await authApi.login(credentials);
    return persistSession(resp);
  };

  const register = async (payload) => {
    const resp = await authApi.register(payload);
    return persistSession(resp);
  };

  const logout = () => {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(USER_KEY);
    setToken('');
    setUser(null);
  };

  return (
    <AuthContext.Provider value={{ user, token, checking, login, register, logout }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
