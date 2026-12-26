import axios from 'axios';

export const API_BASE_URL = import.meta.env.VITE_API_URL || 'http://localhost:8080';

const api = axios.create({
  baseURL: API_BASE_URL,
  headers: {
    'Content-Type': 'application/json'
  }
});

api.interceptors.request.use((config) => {
  const token = localStorage.getItem('tomato_live_token');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

export function extractErrorMessage(err) {
  if (err?.response?.data?.message) {
    return err.response.data.message;
  }
  if (err?.response?.data?.error) {
    return `${err.response.data.error} (${err.response.status})`;
  }
  if (err?.message) {
    return err.message;
  }
  return 'Request failed';
}

export const authApi = {
  register: (payload) => api.post('/api/auth/register', payload).then((r) => r.data),
  login: (payload) => api.post('/api/auth/login', payload).then((r) => r.data),
  me: () => api.get('/api/auth/me').then((r) => r.data)
};

export const restaurantApi = {
  list: () => api.get('/api/restaurants').then((r) => r.data),
  get: (id) => api.get(`/api/restaurants/${encodeURIComponent(id)}`).then((r) => r.data),
  update: (id, payload) => api.put(`/api/restaurants/${encodeURIComponent(id)}`, payload).then((r) => r.data)
};

export const orderApi = {
  create: (payload, idempotencyKey) =>
    api.post('/api/orders', payload, {
      headers: { 'Idempotency-Key': idempotencyKey }
    }).then((r) => r.data),
  list: () => api.get('/api/orders').then((r) => r.data),
  get: (id) => api.get(`/api/orders/${encodeURIComponent(id)}`).then((r) => r.data),
  updateStatus: (id, status, reason) =>
    api.post(`/api/orders/${encodeURIComponent(id)}/status`, { status, reason }).then((r) => r.data)
};

export const riderApi = {
  list: () => api.get('/api/riders').then((r) => r.data),
  get: (id) => api.get(`/api/riders/${encodeURIComponent(id)}`).then((r) => r.data),
  sendLocation: (id, payload) =>
    api.post(`/api/riders/${encodeURIComponent(id)}/location`, payload).then((r) => r.data),
  getOffers: (id) => api.get(`/api/riders/${encodeURIComponent(id)}/offers`).then((r) => r.data),
  acceptOffer: (id, offerId) =>
    api.post(`/api/riders/${encodeURIComponent(id)}/offers/${encodeURIComponent(offerId)}/accept`).then((r) => r.data),
  declineOffer: (id, offerId) =>
    api.post(`/api/riders/${encodeURIComponent(id)}/offers/${encodeURIComponent(offerId)}/decline`).then((r) => r.data)
};

export const supportApi = {
  ask: (orderId, question) => api.post('/api/support/ask', { orderId, question }).then((r) => r.data)
};

export const adminApi = {
  analytics: () => api.get('/api/admin/analytics').then((r) => r.data)
};

export default api;
