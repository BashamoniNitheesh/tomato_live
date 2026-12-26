import React, { useEffect, useState } from 'react';
import { ArrowRight, Bike, Clock, MapPin, ShieldCheck, Store, Utensils } from 'lucide-react';
import { restaurantApi, extractErrorMessage } from '../services/api';
import { useAuth } from '../context/AuthContext';

export default function LandingPage({ navigate, onSelectRestaurant }) {
  const { user } = useAuth();
  const [restaurants, setRestaurants] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    restaurantApi
      .list()
      .then(setRestaurants)
      .catch((err) => setError(extractErrorMessage(err)))
      .finally(() => setLoading(false));
  }, []);

  return (
    <div>
      <section className="hero">
        <div>
          <span className="eyebrow">TOMATO LIVE DISPATCH PLATFORM</span>
          <h1>
            Fresh food, <em>real-time</em> dispatch.
          </h1>
          <p>
            End-to-end food ordering, asynchronous Redis Stream rider matching, transaction-safe capacity locks,
            and live Server-Sent Events tracking engineered for 50,000+ daily orders.
          </p>
          <div className="hero-actions">
            {user ? (
              <button
                className="btn"
                onClick={() =>
                  navigate(
                    user.role === 'CUSTOMER'
                      ? 'place-order'
                      : user.role === 'RESTAURANT'
                      ? 'restaurant'
                      : user.role === 'RIDER'
                      ? 'rider'
                      : 'admin'
                  )
                }
              >
                Open {user.role.toLowerCase()} workspace <ArrowRight size={16} />
              </button>
            ) : (
              <>
                <button className="btn" onClick={() => navigate('register')}>
                  Create account <ArrowRight size={16} />
                </button>
                <button className="btn btn-secondary" onClick={() => navigate('login')}>
                  Sign in to portal
                </button>
              </>
            )}
          </div>
        </div>

        <div className="hero-card">
          <div className="hero-metric">
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontWeight: 700 }}>
              <Bike size={18} color="#e54331" /> Redis GEO Rider Search
            </span>
            <span className="badge badge-brand">5s GPS Cadence</span>
          </div>
          <div className="hero-metric">
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontWeight: 700 }}>
              <ShieldCheck size={18} color="#15803d" /> Concurrency Locks
            </span>
            <span className="badge badge-ok">0 Double Assigns</span>
          </div>
          <div className="hero-metric">
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontWeight: 700 }}>
              <Clock size={18} color="#b45309" /> Live SSE + ETA
            </span>
            <span className="badge badge-warn">Redis Pub/Sub</span>
          </div>
        </div>
      </section>

      <div className="section-header">
        <div>
          <span className="eyebrow">PARTNER KITCHENS</span>
          <h2>Live Restaurants on Tomato Live</h2>
        </div>
        {user?.role === 'CUSTOMER' && (
          <button className="btn btn-secondary" onClick={() => navigate('place-order')}>
            Place an order <ArrowRight size={15} />
          </button>
        )}
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      {loading ? (
        <div className="card">Loading partner restaurants from Tomato Live backend...</div>
      ) : restaurants.length === 0 ? (
        <div className="empty-state">
          <Store size={28} />
          <h3>No restaurants registered yet</h3>
          <p>Register a RESTAURANT account to list a kitchen and start receiving orders.</p>
          <button className="btn" onClick={() => navigate('register')}>
            Register Restaurant
          </button>
        </div>
      ) : (
        <div className="grid-3">
          {restaurants.map((rest) => (
            <article key={rest.id} className="card" style={{ display: 'grid', gap: 10 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'start', gap: 8 }}>
                <div>
                  <span className="badge badge-brand" style={{ marginBottom: 6 }}>
                    <Utensils size={12} /> {rest.cuisine || 'Kitchen'}
                  </span>
                  <h3 style={{ margin: '4px 0' }}>{rest.name}</h3>
                </div>
                <span className={`badge ${rest.open ? 'badge-ok' : 'badge-danger'}`}>
                  {rest.open ? 'Open' : 'Closed'}
                </span>
              </div>
              <p style={{ margin: 0, fontSize: 13, color: '#6d625f', display: 'flex', alignItems: 'center', gap: 6 }}>
                <MapPin size={14} /> {rest.address}
              </p>
              <div style={{ fontSize: 12, color: '#6d625f' }}>
                {(rest.menu || []).length} menu items available
              </div>
              <button
                className="btn btn-secondary btn-sm"
                onClick={() => {
                  onSelectRestaurant(rest.id);
                  navigate(user?.role === 'CUSTOMER' ? 'place-order' : 'register');
                }}
              >
                {user?.role === 'CUSTOMER' ? 'Order from kitchen' : 'Register as customer to order'}
              </button>
            </article>
          ))}
        </div>
      )}
    </div>
  );
}
