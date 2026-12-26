import React from 'react';
import { MapPin, Navigation } from 'lucide-react';

export default function LiveMapCanvas({ restaurant, order, tracking }) {
  const points = [];
  if (restaurant) {
    points.push({ label: 'Kitchen', lat: restaurant.lat, lng: restaurant.lng, color: '#b45309' });
  }
  if (order) {
    points.push({ label: 'Customer', lat: order.deliveryLat, lng: order.deliveryLng, color: '#15803d' });
  }
  if (tracking && tracking.lat != null && tracking.lng != null) {
    points.push({ label: 'Rider', lat: tracking.lat, lng: tracking.lng, color: '#e54331' });
  }

  if (points.length === 0) {
    return (
      <div className="empty-state">
        <MapPin size={24} />
        <p>Waiting for location coordinates...</p>
      </div>
    );
  }

  const lats = points.map((p) => p.lat);
  const lngs = points.map((p) => p.lng);
  const minLat = Math.min(...lats) - 0.004;
  const maxLat = Math.max(...lats) + 0.004;
  const minLng = Math.min(...lngs) - 0.004;
  const maxLng = Math.max(...lngs) + 0.004;
  const latSpan = Math.max(0.008, maxLat - minLat);
  const lngSpan = Math.max(0.008, maxLng - minLng);

  const project = (p) => ({
    x: 40 + ((p.lng - minLng) / lngSpan) * 420,
    y: 200 - ((p.lat - minLat) / latSpan) * 160
  });

  const projected = points.map((p) => ({ ...p, ...project(p) }));
  const kitchenPt = projected.find((p) => p.label === 'Kitchen');
  const customerPt = projected.find((p) => p.label === 'Customer');
  const riderPt = projected.find((p) => p.label === 'Rider');

  return (
    <div className="card" style={{ padding: 16, background: '#fcf8f5' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
        <strong style={{ fontSize: 13, display: 'inline-flex', alignItems: 'center', gap: 6 }}>
          <Navigation size={15} color="#e54331" /> Live Dispatch Telemetry Map
        </strong>
        <span className="mono" style={{ color: '#6d625f' }}>
          {riderPt ? `${riderPt.lat.toFixed(5)}, ${riderPt.lng.toFixed(5)}` : 'Rider GPS unavailable'}
        </span>
      </div>

      <svg viewBox="0 0 500 240" style={{ width: '100%', height: 220, background: '#fff', borderRadius: 12, border: '1px solid #ede3de' }}>
        <defs>
          <pattern id="grid" width="25" height="25" patternUnits="userSpaceOnUse">
            <path d="M 25 0 L 0 0 0 25" fill="none" stroke="#f5efeb" strokeWidth="1" />
          </pattern>
        </defs>
        <rect width="500" height="240" fill="url(#grid)" />

        {kitchenPt && customerPt && (
          <line
            x1={kitchenPt.x}
            y1={kitchenPt.y}
            x2={customerPt.x}
            y2={customerPt.y}
            stroke="#dfd3cd"
            strokeDasharray="6 4"
            strokeWidth="2"
          />
        )}

        {riderPt && customerPt && (
          <line
            x1={riderPt.x}
            y1={riderPt.y}
            x2={customerPt.x}
            y2={customerPt.y}
            stroke="#e54331"
            strokeWidth="2.5"
          />
        )}

        {projected.map((pt) => (
          <g key={pt.label} transform={`translate(${pt.x}, ${pt.y})`}>
            <circle r="10" fill={pt.color} opacity="0.18" />
            <circle r="6" fill={pt.color} stroke="#fff" strokeWidth="2" />
            <text y="-12" textAnchor="middle" fontSize="11" fontWeight="700" fill="#201c1b">
              {pt.label}
            </text>
          </g>
        ))}
      </svg>
    </div>
  );
}
