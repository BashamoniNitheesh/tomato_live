import React, { useEffect, useState } from 'react';
import { RefreshCw, Radio, Clock, MapPin } from 'lucide-react';
import { useOrderTracking } from '../hooks/useOrderTracking';
import { orderApi, restaurantApi, extractErrorMessage } from '../services/api';
import StatusTimeline from '../components/StatusTimeline';
import LiveMapCanvas from '../components/LiveMapCanvas';
import SupportAssistant from '../components/SupportAssistant';

export default function OrderTrackingPage({ orderId: initialOrderId }) {
  const [inputOrderId, setInputOrderId] = useState(initialOrderId || '');
  const [activeOrderId, setActiveOrderId] = useState(initialOrderId || '');
  const [restaurant, setRestaurant] = useState(null);
  const [actionMsg, setActionMsg] = useState('');

  const { order, tracking, connected, loading, error, refreshOrder } = useOrderTracking(activeOrderId);

  useEffect(() => {
    if (initialOrderId) {
      setInputOrderId(initialOrderId);
      setActiveOrderId(initialOrderId);
    }
  }, [initialOrderId]);

  useEffect(() => {
    if (!order?.restaurantId) {
      setRestaurant(null);
      return;
    }
    restaurantApi.get(order.restaurantId).then(setRestaurant).catch(() => setRestaurant(null));
  }, [order?.restaurantId]);

  const handleCancel = async () => {
    if (!order) return;
    setActionMsg('');
    try {
      await orderApi.updateStatus(order.id, 'CANCELLED', 'Cancelled by user');
      setActionMsg('Order cancelled.');
      refreshOrder();
    } catch (err) {
      setActionMsg(extractErrorMessage(err));
    }
  };

  const etaDisplay =
    tracking?.etaMinutes !== null && tracking?.etaMinutes !== undefined
      ? `${tracking.etaMinutes} min`
      : 'Unavailable (awaiting rider GPS)';

  return (
    <div style={{ display: 'grid', gap: 20 }}>
      <div className="section-header">
        <div>
          <span className="eyebrow">LIVE ORDER STREAM</span>
          <h2>Track Your Delivery</h2>
        </div>
        <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
          <span className={`badge ${connected ? 'badge-ok' : 'badge-warn'}`}>
            <Radio size={12} /> {connected ? 'SSE Connected' : 'SSE Standby'}
          </span>
          {activeOrderId && (
            <button className="btn btn-outline btn-sm" onClick={refreshOrder}>
              <RefreshCw size={14} /> Refresh
            </button>
          )}
        </div>
      </div>

      <div className="card" style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
        <input
          style={{ flex: 1, minWidth: 220 }}
          value={inputOrderId}
          onChange={(e) => setInputOrderId(e.target.value)}
          placeholder="Paste an order UUID to subscribe to live tracking..."
        />
        <button className="btn" onClick={() => setActiveOrderId(inputOrderId.trim())}>
          Subscribe Live Stream
        </button>
      </div>

      {error && <div className="alert alert-error">{error}</div>}
      {actionMsg && <div className="alert alert-info">{actionMsg}</div>}

      {loading && !order && <div className="card">Loading order tracking state...</div>}

      {order && (
        <>
          <div className="card">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'start', flexWrap: 'wrap', gap: 12 }}>
              <div>
                <span className="mono" style={{ color: '#6d625f' }}>Order #{order.id}</span>
                <h3 style={{ margin: '6px 0' }}>
                  Status: <span style={{ color: '#e54331' }}>{tracking?.status || order.status}</span>
                </h3>
                <div style={{ fontSize: 13, color: '#6d625f' }}>
                  Payment: <strong>{order.paymentStatus}</strong> · Total: <strong>₹{order.total}</strong>
                </div>
              </div>

              <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexWrap: 'wrap' }}>
                <div className="badge badge-brand" style={{ padding: '8px 14px', fontSize: 13 }}>
                  <Clock size={14} /> ETA: {etaDisplay}
                </div>
                {['PLACED', 'ACCEPTED', 'READY'].includes(order.status) && (
                  <button className="btn btn-outline btn-sm" onClick={handleCancel}>
                    Cancel Order
                  </button>
                )}
              </div>
            </div>

            <StatusTimeline status={tracking?.status || order.status} />

            <div className="grid-3" style={{ marginTop: 12 }}>
              <div style={{ padding: 12, borderRadius: 12, background: '#faf4ef' }}>
                <small style={{ color: '#6d625f' }}>Assigned Rider</small>
                <div className="mono" style={{ fontWeight: 700, marginTop: 4 }}>
                  {tracking?.riderId || order.riderId || 'Awaiting assignment'}
                </div>
              </div>
              <div style={{ padding: 12, borderRadius: 12, background: '#faf4ef' }}>
                <small style={{ color: '#6d625f' }}>Live Coordinates</small>
                <div className="mono" style={{ fontWeight: 700, marginTop: 4 }}>
                  {tracking?.lat != null && tracking?.lng != null
                    ? `${tracking.lat.toFixed(5)}, ${tracking.lng.toFixed(5)}`
                    : 'Unavailable'}
                </div>
              </div>
              <div style={{ padding: 12, borderRadius: 12, background: '#faf4ef' }}>
                <small style={{ color: '#6d625f' }}>Tracking Mode</small>
                <div style={{ fontWeight: 700, marginTop: 4 }}>
                  {tracking?.trackingStatus || 'INITIALIZING'}
                </div>
              </div>
            </div>

            <p style={{ marginTop: 14, marginBottom: 0, fontSize: 13, color: '#6d625f', display: 'flex', alignItems: 'center', gap: 6 }}>
              <MapPin size={14} /> Dropoff: {order.deliveryAddress}
            </p>
          </div>

          <div className="grid-2" style={{ alignItems: 'start' }}>
            <LiveMapCanvas restaurant={restaurant} order={order} tracking={tracking} />
            <SupportAssistant orderId={order.id} />
          </div>
        </>
      )}
    </div>
  );
}
