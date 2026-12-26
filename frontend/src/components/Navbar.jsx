import React from 'react';
import { Flame, LogOut } from 'lucide-react';
import { useAuth } from '../context/AuthContext';

export default function Navbar({ route, navigate }) {
  const { user, logout } = useAuth();

  const roleHome = (role) => {
    switch (role) {
      case 'CUSTOMER': return 'customer';
      case 'RESTAURANT': return 'restaurant';
      case 'RIDER': return 'rider';
      case 'ADMIN': return 'admin';
      default: return 'landing';
    }
  };

  return (
    <header className="navbar">
      <div className="brand" onClick={() => navigate('landing')}>
        <Flame size={22} color="#e54331" />
        <span>TOMATO <span className="brand-accent">LIVE</span></span>
      </div>

      <nav className="nav-links">
        <span className={`nav-link ${route === 'landing' ? 'active' : ''}`} onClick={() => navigate('landing')}>
          Home
        </span>
        {user && user.role === 'CUSTOMER' && (
          <>
            <span className={`nav-link ${route === 'customer' ? 'active' : ''}`} onClick={() => navigate('customer')}>
              Customer Hub
            </span>
            <span className={`nav-link ${route === 'place-order' ? 'active' : ''}`} onClick={() => navigate('place-order')}>
              Place Order
            </span>
            <span className={`nav-link ${route === 'track' ? 'active' : ''}`} onClick={() => navigate('track')}>
              Live Tracking
            </span>
          </>
        )}
        {user && user.role === 'RESTAURANT' && (
          <span className={`nav-link ${route === 'restaurant' ? 'active' : ''}`} onClick={() => navigate('restaurant')}>
            Kitchen Console
          </span>
        )}
        {user && user.role === 'RIDER' && (
          <span className={`nav-link ${route === 'rider' ? 'active' : ''}`} onClick={() => navigate('rider')}>
            Rider Console
          </span>
        )}
        {user && user.role === 'ADMIN' && (
          <>
            <span className={`nav-link ${route === 'admin' ? 'active' : ''}`} onClick={() => navigate('admin')}>
              Operations &amp; Dispatch
            </span>
            <span className={`nav-link ${route === 'track' ? 'active' : ''}`} onClick={() => navigate('track')}>
              Track Order
            </span>
          </>
        )}
      </nav>

      <div className="nav-actions">
        {user ? (
          <>
            <span className="role-pill" onClick={() => navigate(roleHome(user.role))} style={{ cursor: 'pointer' }}>
              {user.role} · {user.name || user.email}
            </span>
            <button className="btn btn-outline btn-sm" onClick={() => { logout(); navigate('landing'); }}>
              <LogOut size={14} /> Sign out
            </button>
          </>
        ) : (
          <>
            <button className="btn btn-outline btn-sm" onClick={() => navigate('login')}>
              Sign in
            </button>
            <button className="btn btn-sm" onClick={() => navigate('register')}>
              Get started
            </button>
          </>
        )}
      </div>
    </header>
  );
}
