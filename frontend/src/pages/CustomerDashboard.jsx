import React, { useEffect, useState } from 'react';
import { PlusCircle, RefreshCw, Navigation } from 'lucide-react';
import { orderApi, extractErrorMessage } from '../services/api';

export default function CustomerDashboard({ navigate, onTrackOrder }) {
  const [orders, setOrders] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadOrders = () => {
    setLoading(true);
    orderApi
      .list()
      .then(setOrders)
      .catch((err) => setError(extractErrorMessage(err)))
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    loadOrders();
  }, []);

  const activeOrders = orders.filter((o) => !['DELIVERED', 'CANCELLED'].includes(o.status));
  const pastOrders = orders.filter((o) => ['DELIVERED', 'CANCELLED'].includes(o.status));

  return (
    <div style={{ display: 'grid', gap: 22 }}>
      <div className="section-header">
        <div>
          <span className="eyebrow">CUSTOMER HUB</span>
          <h2>Your Orders</h2>
        </div>
        <div style={{ display: 'flex', gap: 10 }}>
          <button className="btn btn-outline btn-sm" onClick={loadOrders}>
            <RefreshCw size={14} /> Refresh
          </button>
          <button className="btn btn-sm" onClick={() => navigate('place-order')}>
            <PlusCircle size={15} /> Place New Order
          </button>
        </div>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      {loading ? (
        <div className="card">Loading your Tomato Live orders...</div>
      ) : orders.length === 0 ? (
        <div className="empty-state">
          <h3>No orders placed yet</h3>
          <p>Browse our partner restaurants and place your first tracked delivery.</p>
          <button className="btn" onClick={() => navigate('place-order')}>
            Browse Restaurants &amp; Order
          </button>
        </div>
      ) : (
        <>
          <div className="grid-3">
            <div className="card stat-card">
              <small>Active Orders</small>
              <strong>{activeOrders.length}</strong>
            </div>
            <div className="card stat-card">
              <small>Completed / Past</small>
              <strong>{pastOrders.length}</strong>
            </div>
            <div className="card stat-card">
              <small>Total Orders</small>
              <strong>{orders.length}</strong>
            </div>
          </div>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Order ID</th>
                  <th>Status</th>
                  <th>Payment</th>
                  <th>Total</th>
                  <th>Rider</th>
                  <th>Address</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {orders.map((o) => (
                  <tr key={o.id}>
                    <td className="mono">{o.id.slice(0, 8)}...</td>
                    <td><span className="badge badge-brand">{o.status}</span></td>
                    <td>{o.paymentStatus}</td>
                    <td><strong>₹{o.total}</strong></td>
                    <td className="mono">{o.riderId ? `${o.riderId.slice(0, 8)}...` : '—'}</td>
                    <td>{o.deliveryAddress}</td>
                    <td>
                      <button className="btn btn-secondary btn-sm" onClick={() => onTrackOrder(o.id)}>
                        <Navigation size={13} /> Track Live
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </>
      )}
    </div>
  );
}
