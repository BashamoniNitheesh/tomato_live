import React, { useEffect, useState } from 'react';
import { CheckCircle2, RefreshCw } from 'lucide-react';
import { orderApi, restaurantApi, extractErrorMessage } from '../services/api';
import { useAuth } from '../context/AuthContext';

export default function RestaurantDashboard() {
  const { user } = useAuth();
  const [orders, setOrders] = useState([]);
  const [restaurant, setRestaurant] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const loadData = async () => {
    setLoading(true);
    setError('');
    try {
      const [orderList, restData] = await Promise.all([
        orderApi.list(),
        user?.actorId ? restaurantApi.get(user.actorId) : Promise.resolve(null)
      ]);
      setOrders(orderList);
      setRestaurant(restData);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const markReady = async (orderId) => {
    setNotice('');
    setError('');
    try {
      await orderApi.updateStatus(orderId, 'READY', 'Prepared and ready for rider pickup');
      setNotice(`Order ${orderId.slice(0, 8)}... marked READY and queued into Redis Stream dispatch.`);
      loadData();
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const toggleOpen = async () => {
    if (!restaurant) return;
    try {
      const updated = await restaurantApi.update(restaurant.id, { open: !restaurant.open });
      setRestaurant(updated);
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  return (
    <div style={{ display: 'grid', gap: 20 }}>
      <div className="section-header">
        <div>
          <span className="eyebrow">RESTAURANT KITCHEN CONSOLE</span>
          <h2>{restaurant?.name || 'Incoming Orders'}</h2>
        </div>
        <div style={{ display: 'flex', gap: 10 }}>
          {restaurant && (
            <button className="btn btn-secondary btn-sm" onClick={toggleOpen}>
              Kitchen Status: {restaurant.open ? 'OPEN (Click to Close)' : 'CLOSED (Click to Open)'}
            </button>
          )}
          <button className="btn btn-outline btn-sm" onClick={loadData}>
            <RefreshCw size={14} /> Refresh
          </button>
        </div>
      </div>

      {error && <div className="alert alert-error">{error}</div>}
      {notice && <div className="alert alert-ok">{notice}</div>}

      <div className="grid-4">
        <div className="card stat-card"><small>Total Kitchen Orders</small><strong>{orders.length}</strong></div>
        <div className="card stat-card"><small>Awaiting Payment (PLACED)</small><strong>{orders.filter((o) => o.status === 'PLACED').length}</strong></div>
        <div className="card stat-card"><small>Preparing (ACCEPTED)</small><strong>{orders.filter((o) => o.status === 'ACCEPTED').length}</strong></div>
        <div className="card stat-card"><small>Ready / Dispatched</small><strong>{orders.filter((o) => o.status === 'READY').length}</strong></div>
      </div>

      {loading ? (
        <div className="card">Loading kitchen queue...</div>
      ) : orders.length === 0 ? (
        <div className="empty-state">
          <h3>No incoming orders yet</h3>
          <p>When customers order from your restaurant and payment succeeds, orders appear here to mark READY.</p>
        </div>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Order ID</th>
                <th>Items</th>
                <th>Total</th>
                <th>Payment</th>
                <th>Status</th>
                <th>Rider</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {orders.map((o) => (
                <tr key={o.id}>
                  <td className="mono">{o.id.slice(0, 8)}...</td>
                  <td>{(o.items || []).map((i) => `${i.name} × ${i.quantity}`).join(', ')}</td>
                  <td><strong>₹{o.total}</strong></td>
                  <td>{o.paymentStatus}</td>
                  <td><span className="badge badge-brand">{o.status}</span></td>
                  <td className="mono">{o.riderId ? `${o.riderId.slice(0, 8)}...` : '—'}</td>
                  <td>
                    {o.status === 'ACCEPTED' ? (
                      <button className="btn btn-sm" onClick={() => markReady(o.id)}>
                        <CheckCircle2 size={14} /> Mark READY
                      </button>
                    ) : (
                      <span style={{ fontSize: 12, color: '#6d625f' }}>
                        {o.status === 'PLACED' ? 'Awaiting payment webhook' : 'No action required'}
                      </span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
