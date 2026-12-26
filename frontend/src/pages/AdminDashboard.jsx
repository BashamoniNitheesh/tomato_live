import React, { useEffect, useState } from 'react';
import { RefreshCw, Navigation } from 'lucide-react';
import { adminApi, orderApi, riderApi, extractErrorMessage } from '../services/api';

export default function AdminDashboard({ onTrackOrder }) {
  const [analytics, setAnalytics] = useState(null);
  const [orders, setOrders] = useState([]);
  const [riders, setRiders] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadAll = async () => {
    setLoading(true);
    setError('');
    try {
      const [stats, orderList, riderList] = await Promise.all([
        adminApi.analytics(),
        orderApi.list(),
        riderApi.list()
      ]);
      setAnalytics(stats);
      setOrders(orderList);
      setRiders(riderList);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  return (
    <div style={{ display: 'grid', gap: 22 }}>
      <div className="section-header">
        <div>
          <span className="eyebrow">OPERATIONS &amp; DISPATCH MONITORING</span>
          <h2>Tomato Live Control Center</h2>
        </div>
        <button className="btn btn-outline btn-sm" onClick={loadAll}>
          <RefreshCw size={14} /> Refresh Telemetry
        </button>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      {loading && !analytics ? (
        <div className="card">Loading real-time operations analytics...</div>
      ) : (
        <>
          {analytics && (
            <div className="grid-4">
              <div className="card stat-card">
                <small>Total Orders</small>
                <strong>{analytics.totalOrders}</strong>
              </div>
              <div className="card stat-card">
                <small>Online / Total Riders</small>
                <strong>{analytics.onlineRiders} / {analytics.totalRiders}</strong>
              </div>
              <div className="card stat-card">
                <small>Active Fleet Capacity Used</small>
                <strong>{analytics.usedRiderCapacity} / {analytics.totalRiderCapacity}</strong>
              </div>
              <div className="card stat-card">
                <small>Pending Dispatch Offers</small>
                <strong>{analytics.pendingOffers}</strong>
              </div>
            </div>
          )}

          {analytics && (
            <div className="grid-2">
              <div className="card">
                <h3 style={{ marginTop: 0 }}>Order Pipeline Breakdown</h3>
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10 }}>
                  {Object.entries(analytics.ordersByStatus || {}).map(([st, count]) => (
                    <div key={st} className="badge badge-brand" style={{ padding: '8px 12px', fontSize: 12 }}>
                      {st}: {count}
                    </div>
                  ))}
                </div>
              </div>

              <div className="card">
                <h3 style={{ marginTop: 0 }}>Delay Classification Summary</h3>
                {(analytics.delayedOrders || []).length === 0 ? (
                  <p style={{ color: '#15803d', fontSize: 13 }}>No delayed active orders detected.</p>
                ) : (
                  <div style={{ display: 'grid', gap: 8 }}>
                    {analytics.delayedOrders.map((d) => (
                      <div key={d.orderId} style={{ padding: 10, borderRadius: 10, background: '#fef3c7', fontSize: 13 }}>
                        <strong>{d.category}</strong> · Order <span className="mono">{d.orderId.slice(0, 8)}...</span> ({d.elapsedMinutes}m)
                        <div style={{ fontSize: 12, color: '#6d625f' }}>{d.reason}</div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          )}

          <div className="card">
            <h3 style={{ marginTop: 0 }}>Rider Fleet Status</h3>
            {riders.length === 0 ? (
              <div className="empty-state">No riders registered yet.</div>
            ) : (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Rider</th>
                      <th>Status</th>
                      <th>Load / Capacity</th>
                      <th>Live Coordinates</th>
                      <th>Last Heartbeat</th>
                    </tr>
                  </thead>
                  <tbody>
                    {riders.map((r) => (
                      <tr key={r.id}>
                        <td><strong>{r.name}</strong> <span className="mono" style={{ color: '#6d625f' }}>({r.id.slice(0, 8)})</span></td>
                        <td>
                          <span className={`badge ${r.status === 'ONLINE' ? 'badge-ok' : 'badge-danger'}`}>
                            {r.status}
                          </span>
                        </td>
                        <td>{r.activeOrderCount} / {r.maxCapacity}</td>
                        <td className="mono">{r.lat != null ? `${r.lat.toFixed(5)}, ${r.lng.toFixed(5)}` : 'Unavailable'}</td>
                        <td>{r.lastSeenAt ? new Date(r.lastSeenAt).toLocaleString() : 'Never'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>

          <div className="card">
            <h3 style={{ marginTop: 0 }}>All Orders</h3>
            {orders.length === 0 ? (
              <div className="empty-state">No orders in the system yet.</div>
            ) : (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Order ID</th>
                      <th>Status</th>
                      <th>Payment</th>
                      <th>Total</th>
                      <th>Rider</th>
                      <th>Track</th>
                    </tr>
                  </thead>
                  <tbody>
                    {orders.map((o) => (
                      <tr key={o.id}>
                        <td className="mono">{o.id}</td>
                        <td><span className="badge badge-brand">{o.status}</span></td>
                        <td>{o.paymentStatus}</td>
                        <td>₹{o.total}</td>
                        <td className="mono">{o.riderId || '—'}</td>
                        <td>
                          <button className="btn btn-secondary btn-sm" onClick={() => onTrackOrder(o.id)}>
                            <Navigation size={13} /> Inspect
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </div>
  );
}
