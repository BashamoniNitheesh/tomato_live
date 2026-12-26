import React, { useEffect, useState } from 'react';
import { Minus, Plus, ShoppingBag } from 'lucide-react';
import { orderApi, restaurantApi, extractErrorMessage } from '../services/api';

export default function OrderPlacementPage({ initialRestaurantId, onOrderCreated }) {
  const [restaurants, setRestaurants] = useState([]);
  const [selectedId, setSelectedId] = useState(initialRestaurantId || '');
  const [cart, setCart] = useState({});
  const [address, setAddress] = useState('Road No. 12, Banjara Hills, Hyderabad');
  const [lat, setLat] = useState('17.4126');
  const [lng, setLng] = useState('78.4398');
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    restaurantApi
      .list()
      .then((list) => {
        setRestaurants(list);
        if (!selectedId && list.length > 0) {
          setSelectedId(list[0].id);
        }
      })
      .catch((err) => setError(extractErrorMessage(err)))
      .finally(() => setLoading(false));
  }, []);

  const currentRestaurant = restaurants.find((r) => r.id === selectedId);
  const menu = currentRestaurant?.menu || [];

  const adjustQty = (itemName, delta) => {
    setCart((prev) => {
      const next = Math.max(0, (prev[itemName] || 0) + delta);
      const copy = { ...prev };
      if (next === 0) delete copy[itemName];
      else copy[itemName] = next;
      return copy;
    });
  };

  const selectedItems = menu
    .filter((m) => (cart[m.name] || 0) > 0)
    .map((m) => ({
      name: m.name,
      quantity: cart[m.name],
      price: Number(m.price)
    }));

  const total = selectedItems.reduce((sum, item) => sum + item.price * item.quantity, 0);

  const handlePlaceOrder = async (e) => {
    e.preventDefault();
    if (!selectedId || selectedItems.length === 0) {
      setError('Select a restaurant and at least one menu item.');
      return;
    }
    setSubmitting(true);
    setError('');
    try {
      const idempotencyKey = crypto.randomUUID();
      const order = await orderApi.create(
        {
          restaurantId: selectedId,
          deliveryAddress: address,
          deliveryLat: Number(lat),
          deliveryLng: Number(lng),
          items: selectedItems
        },
        idempotencyKey
      );
      setCart({});
      onOrderCreated(order.id);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  if (loading) {
    return <div className="card">Loading Tomato Live restaurants and menus...</div>;
  }

  return (
    <div>
      <div className="section-header">
        <div>
          <span className="eyebrow">NEW ORDER</span>
          <h2>Place an Order</h2>
        </div>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      {restaurants.length === 0 ? (
        <div className="empty-state">
          <h3>No open restaurants found</h3>
          <p>Register a restaurant partner first so customers can browse its menu.</p>
        </div>
      ) : (
        <div className="grid-2" style={{ alignItems: 'start' }}>
          <div className="card">
            <div className="field" style={{ marginBottom: 16 }}>
              <label>Choose Restaurant</label>
              <select
                value={selectedId}
                onChange={(e) => {
                  setSelectedId(e.target.value);
                  setCart({});
                }}
              >
                {restaurants.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name} ({r.cuisine || 'Kitchen'}) {r.open ? '' : '[CLOSED]'}
                  </option>
                ))}
              </select>
            </div>

            <div style={{ display: 'grid', gap: 12 }}>
              {menu.map((item) => {
                const qty = cart[item.name] || 0;
                return (
                  <div
                    key={item.name}
                    style={{
                      display: 'flex',
                      justifyContent: 'space-between',
                      alignItems: 'center',
                      gap: 12,
                      padding: 12,
                      border: '1px solid #ede3de',
                      borderRadius: 12
                    }}
                  >
                    <div>
                      <strong style={{ fontSize: 15 }}>{item.name}</strong>
                      <div style={{ fontSize: 12, color: '#6d625f', margin: '3px 0' }}>{item.description}</div>
                      <strong style={{ color: '#e54331' }}>₹{item.price}</strong>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <button type="button" className="btn btn-secondary btn-sm" onClick={() => adjustQty(item.name, -1)}>
                        <Minus size={14} />
                      </button>
                      <span style={{ minWidth: 18, textAlign: 'center', fontWeight: 700 }}>{qty}</span>
                      <button type="button" className="btn btn-secondary btn-sm" onClick={() => adjustQty(item.name, 1)}>
                        <Plus size={14} />
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>

          <form className="card form-grid" onSubmit={handlePlaceOrder}>
            <h3 style={{ margin: 0, display: 'flex', alignItems: 'center', gap: 8 }}>
              <ShoppingBag size={18} color="#e54331" /> Delivery &amp; Checkout
            </h3>

            <div className="field">
              <label>Delivery Address</label>
              <input required value={address} onChange={(e) => setAddress(e.target.value)} />
            </div>

            <div className="grid-2">
              <div className="field">
                <label>Delivery Latitude</label>
                <input type="number" step="any" required value={lat} onChange={(e) => setLat(e.target.value)} />
              </div>
              <div className="field">
                <label>Delivery Longitude</label>
                <input type="number" step="any" required value={lng} onChange={(e) => setLng(e.target.value)} />
              </div>
            </div>

            <div style={{ borderTop: '1px solid #ede3de', paddingTop: 12 }}>
              {selectedItems.length === 0 ? (
                <p style={{ color: '#6d625f', fontSize: 13 }}>Add menu items from the left to build your cart.</p>
              ) : (
                selectedItems.map((it) => (
                  <div key={it.name} style={{ display: 'flex', justifyContent: 'space-between', fontSize: 14, marginBottom: 6 }}>
                    <span>{it.name} × {it.quantity}</span>
                    <strong>₹{(it.price * it.quantity).toFixed(2)}</strong>
                  </div>
                ))
              )}
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 18, fontWeight: 800, marginTop: 12 }}>
                <span>Total</span>
                <span>₹{total.toFixed(2)}</span>
              </div>
            </div>

            <button className="btn" disabled={submitting || selectedItems.length === 0}>
              {submitting ? 'Submitting order...' : 'Place Order (Idempotent)'}
            </button>
          </form>
        </div>
      )}
    </div>
  );
}
