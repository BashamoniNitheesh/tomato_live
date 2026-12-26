import React, { useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { extractErrorMessage } from '../services/api';

function roleDashboard(role) {
  switch (role) {
    case 'CUSTOMER': return 'customer';
    case 'RESTAURANT': return 'restaurant';
    case 'RIDER': return 'rider';
    case 'ADMIN': return 'admin';
    default: return 'landing';
  }
}

export function LoginPage({ navigate }) {
  const { login } = useAuth();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const handleSubmit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      const resp = await login({ email, password });
      navigate(roleDashboard(resp.role));
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div style={{ maxWidth: 460, margin: '24px auto' }} className="card">
      <span className="eyebrow">WELCOME BACK</span>
      <h2 className="page-title" style={{ marginBottom: 16 }}>Sign in to Tomato Live</h2>
      {error && <div className="alert alert-error">{error}</div>}
      <form className="form-grid" onSubmit={handleSubmit}>
        <div className="field">
          <label>Email</label>
          <input type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@tomato.live" />
        </div>
        <div className="field">
          <label>Password</label>
          <input type="password" required value={password} onChange={(e) => setPassword(e.target.value)} placeholder="••••••••" />
        </div>
        <button className="btn" disabled={busy}>
          {busy ? 'Signing in...' : 'Sign in'}
        </button>
      </form>
      <p style={{ marginTop: 16, fontSize: 13, color: '#6d625f' }}>
        New to Tomato Live?{' '}
        <span style={{ color: '#e54331', fontWeight: 700, cursor: 'pointer' }} onClick={() => navigate('register')}>
          Create an account
        </span>
      </p>
    </div>
  );
}

export function RegisterPage({ navigate }) {
  const { register } = useAuth();
  const [form, setForm] = useState({
    role: 'CUSTOMER',
    name: '',
    email: '',
    password: '',
    phone: '',
    address: 'Banjara Hills, Hyderabad',
    cuisine: 'Multi-Cuisine',
    lat: '17.3850',
    lng: '78.4867',
    capacity: '2'
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  const update = (k, v) => setForm((f) => ({ ...f, [k]: v }));

  const handleSubmit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError('');
    try {
      const payload = {
        role: form.role,
        name: form.name,
        email: form.email,
        password: form.password,
        phone: form.phone || undefined,
        address: form.address || undefined,
        cuisine: form.role === 'RESTAURANT' ? form.cuisine : undefined,
        lat: form.lat !== '' ? Number(form.lat) : undefined,
        lng: form.lng !== '' ? Number(form.lng) : undefined,
        capacity: form.role === 'RIDER' ? Number(form.capacity) : undefined
      };
      const resp = await register(payload);
      navigate(roleDashboard(resp.role));
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div style={{ maxWidth: 540, margin: '24px auto' }} className="card">
      <span className="eyebrow">TOMATO LIVE ONBOARDING</span>
      <h2 className="page-title" style={{ marginBottom: 16 }}>Create your Tomato Live account</h2>
      {error && <div className="alert alert-error">{error}</div>}

      <form className="form-grid" onSubmit={handleSubmit}>
        <div className="field">
          <label>Account Role</label>
          <select value={form.role} onChange={(e) => update('role', e.target.value)}>
            <option value="CUSTOMER">Customer</option>
            <option value="RESTAURANT">Restaurant Partner</option>
            <option value="RIDER">Delivery Rider</option>
            <option value="ADMIN">Operations Admin</option>
          </select>
        </div>

        <div className="grid-2">
          <div className="field">
            <label>{form.role === 'RESTAURANT' ? 'Restaurant Name' : 'Full Name'}</label>
            <input required value={form.name} onChange={(e) => update('name', e.target.value)} placeholder="Name" />
          </div>
          <div className="field">
            <label>Phone</label>
            <input value={form.phone} onChange={(e) => update('phone', e.target.value)} placeholder="+91 9876543210" />
          </div>
        </div>

        <div className="grid-2">
          <div className="field">
            <label>Email</label>
            <input type="email" required value={form.email} onChange={(e) => update('email', e.target.value)} placeholder="user@tomato.live" />
          </div>
          <div className="field">
            <label>Password (min 6 chars)</label>
            <input type="password" minLength={6} required value={form.password} onChange={(e) => update('password', e.target.value)} />
          </div>
        </div>

        {form.role !== 'ADMIN' && (
          <>
            <div className="field">
              <label>{form.role === 'RESTAURANT' ? 'Kitchen Address' : 'Default Address'}</label>
              <input value={form.address} onChange={(e) => update('address', e.target.value)} />
            </div>

            <div className="grid-2">
              <div className="field">
                <label>Latitude</label>
                <input type="number" step="any" value={form.lat} onChange={(e) => update('lat', e.target.value)} />
              </div>
              <div className="field">
                <label>Longitude</label>
                <input type="number" step="any" value={form.lng} onChange={(e) => update('lng', e.target.value)} />
              </div>
            </div>
          </>
        )}

        {form.role === 'RESTAURANT' && (
          <div className="field">
            <label>Cuisine Type</label>
            <input value={form.cuisine} onChange={(e) => update('cuisine', e.target.value)} />
          </div>
        )}

        {form.role === 'RIDER' && (
          <div className="field">
            <label>Carrying Capacity (concurrent orders)</label>
            <input type="number" min={1} max={20} value={form.capacity} onChange={(e) => update('capacity', e.target.value)} />
          </div>
        )}

        <button className="btn" disabled={busy}>
          {busy ? 'Creating account...' : 'Create Tomato Live account'}
        </button>
      </form>
    </div>
  );
}
