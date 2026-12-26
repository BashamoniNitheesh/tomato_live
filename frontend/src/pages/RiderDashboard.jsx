import React, { useEffect, useState } from 'react';
import { Check, MapPin, Navigation, RefreshCw, X } from 'lucide-react';
import { orderApi, riderApi, extractErrorMessage } from '../services/api';
import { useAuth } from '../context/AuthContext';

export default function RiderDashboard() {
  const { user } = useAuth();
  const riderId = user?.actorId;

  const [rider, setRider] = useState(null);
  const [offers, setOffers] = useState([]);
  const [orders, setOrders] = useState([]);
  const [lat, setLat] = useState('17.3850');
  const [lng, setLng] = useState('78.4867');
  const [speed, setSpeed] = useState('25');
  const [heading, setHeading] = useState('90');
  const [autoPing, setAutoPing] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const loadAll = async () => {
    if (!riderId) return;
    setLoading(true);
    setError('');
    try {
      const [riderData, offerResp, orderList] = await Promise.all([
        riderApi.get(riderId),
        riderApi.getOffers(riderId),
        orderApi.list()
      ]);
      setRider(riderData);
      setOffers(offerResp.offers || []);
      setOrders(orderList);
      if (riderData.lat != null) setLat(String(riderData.lat));
      if (riderData.lng != null) setLng(String(riderData.lng));
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadAll();
  }, [riderId]);

  useEffect(() => {
    if (!autoPing || !riderId) return;
    const timer = setInterval(async () => {
      try {
        const nextLat = Number(lat) + 0.0004;
        const nextLng = Number(lng) + 0.0004;
        setLat(nextLat.toFixed(6));
        setLng(nextLng.toFixed(6));
        await riderApi.sendLocation(riderId, {
          lat: nextLat,
          lng: nextLng,
          heading: Number(heading),
          speed: Number(speed)
        });
      } catch (err) {
        setError(extractErrorMessage(err));
      }
    }, 5000);
    return () => clearInterval(timer);
  }, [autoPing, riderId, lat, lng, heading, speed]);

  const sendPing = async (e) => {
    e.preventDefault();
    setNotice('');
    setError('');
    try {
      const res = await riderApi.sendLocation(riderId, {
        lat: Number(lat),
        lng: Number(lng),
        heading: Number(heading),
        speed: Number(speed)
      });
      setNotice(`GPS updated (${res.lat}, ${res.lng}) — Rider status: ${res.status}`);
      loadAll();
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const respondOffer = async (offerId, accept) => {
    setNotice('');
    setError('');
    try {
      if (accept) {
        await riderApi.acceptOffer(riderId, offerId);
        setNotice(`Accepted offer ${offerId.slice(0, 8)}...`);
      } else {
        await riderApi.declineOffer(riderId, offerId);
        setNotice(`Declined offer ${offerId.slice(0, 8)}...`);
      }
      loadAll();
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  const advanceOrder = async (orderId, nextStatus) => {
    setNotice('');
    setError('');
    try {
      await orderApi.updateStatus(orderId, nextStatus, `Rider updated status to ${nextStatus}`);
      setNotice(`Order updated to ${nextStatus}`);
      loadAll();
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  return (
    <div style={{ display: 'grid', gap: 22 }}>
      <div className="section-header">
        <div>
          <span className="eyebrow">RIDER DISPATCH PORTAL</span>
          <h2>{rider?.name || 'Delivery Desk'}</h2>
        </div>
        <button className="btn btn-outline btn-sm" onClick={loadAll}>
          <RefreshCw size={14} /> Refresh Offers &amp; Deliveries
        </button>
      </div>

      {error && <div className="alert alert-error">{error}</div>}
      {notice && <div className="alert alert-ok">{notice}</div>}

      {rider && (
        <div className="grid-4">
          <div className="card stat-card">
            <small>Availability</small>
            <strong style={{ color: rider.status === 'ONLINE' ? '#15803d' : '#b91c1c' }}>{rider.status}</strong>
          </div>
          <div className="card stat-card">
            <small>Active Load / Capacity</small>
            <strong>{rider.activeOrderCount} / {rider.maxCapacity}</strong>
          </div>
          <div className="card stat-card">
            <small>Pending Offers</small>
            <strong>{offers.length}</strong>
          </div>
          <div className="card stat-card">
            <small>Assigned Orders</small>
            <strong>{orders.length}</strong>
          </div>
        </div>
      )}

      <div className="grid-2" style={{ alignItems: 'start' }}>
        <form className="card form-grid" onSubmit={sendPing}>
          <h3 style={{ margin: 0, display: 'flex', alignItems: 'center', gap: 8 }}>
            <MapPin size={18} color="#e54331" /> Location Heartbeat (Redis GEO)
          </h3>
          <div className="grid-2">
            <div className="field">
              <label>Latitude</label>
              <input type="number" step="any" required value={lat} onChange={(e) => setLat(e.target.value)} />
            </div>
            <div className="field">
              <label>Longitude</label>
              <input type="number" step="any" required value={lng} onChange={(e) => setLng(e.target.value)} />
            </div>
          </div>
          <div className="grid-2">
            <div className="field">
              <label>Heading (0-360°)</label>
              <input type="number" min={0} max={360} value={heading} onChange={(e) => setHeading(e.target.value)} />
            </div>
            <div className="field">
              <label>Speed (km/h)</label>
              <input type="number" min={0} max={200} value={speed} onChange={(e) => setSpeed(e.target.value)} />
            </div>
          </div>
          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
            <button className="btn" type="submit">
              <Navigation size={14} /> Send GPS Ping
            </button>
            <button
              type="button"
              className={`btn ${autoPing ? 'btn-secondary' : 'btn-outline'}`}
              onClick={() => setAutoPing((v) => !v)}
            >
              {autoPing ? 'Stop 5s GPS Auto-Stream' : 'Start 5s GPS Auto-Stream'}
            </button>
          </div>
        </form>

        <div className="card">
          <h3 style={{ marginTop: 0 }}>Available Dispatch Offers</h3>
          {loading ? (
            <p>Checking offers...</p>
          ) : offers.length === 0 ? (
            <div className="empty-state">
              <p>No active dispatch offers right now. Send a GPS ping to stay ONLINE near kitchens.</p>
            </div>
          ) : (
            <div style={{ display: 'grid', gap: 12 }}>
              {offers.map((offer) => (
                <div
                  key={offer.offer_id}
                  style={{ padding: 14, borderRadius: 12, border: '1px solid #ede3de', background: '#faf4ef' }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 6 }}>
                    <span className="mono">Order {offer.order_id.slice(0, 8)}...</span>
                    <span className="badge badge-warn">Expires {new Date(offer.expires_at).toLocaleTimeString()}</span>
                  </div>
                  <div style={{ fontSize: 13, color: '#6d625f', marginBottom: 10 }}>
                    Dropoff: {offer.delivery_address || 'Customer address'}
                  </div>
                  <div style={{ display: 'flex', gap: 8 }}>
                    <button className="btn btn-sm" onClick={() => respondOffer(offer.offer_id, true)}>
                      <Check size={14} /> Accept Offer
                    </button>
                    <button className="btn btn-outline btn-sm" onClick={() => respondOffer(offer.offer_id, false)}>
                      <X size={14} /> Decline
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <h3 style={{ marginTop: 0 }}>Your Assigned Deliveries</h3>
        {orders.length === 0 ? (
          <div className="empty-state">No deliveries assigned to you yet.</div>
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Order ID</th>
                  <th>Status</th>
                  <th>Delivery Address</th>
                  <th>Total</th>
                  <th>Next Action</th>
                </tr>
              </thead>
              <tbody>
                {orders.map((o) => (
                  <tr key={o.id}>
                    <td className="mono">{o.id.slice(0, 8)}...</td>
                    <td><span className="badge badge-brand">{o.status}</span></td>
                    <td>{o.deliveryAddress}</td>
                    <td>₹{o.total}</td>
                    <td>
                      {o.status === 'READY' && (
                        <button className="btn btn-sm" onClick={() => advanceOrder(o.id, 'PICKED_UP')}>
                          Mark PICKED_UP
                        </button>
                      )}
                      {o.status === 'PICKED_UP' && (
                        <button className="btn btn-sm" onClick={() => advanceOrder(o.id, 'DELIVERED')}>
                          Mark DELIVERED
                        </button>
                      )}
                      {['DELIVERED', 'CANCELLED'].includes(o.status) && (
                        <span style={{ color: '#6d625f', fontSize: 12 }}>Completed</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
