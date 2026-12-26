import { useEffect, useState } from 'react';
import { API_BASE_URL, orderApi, extractErrorMessage } from '../services/api';
import { useAuth } from '../context/AuthContext';

export function useOrderTracking(orderId) {
  const { token } = useAuth();
  const [order, setOrder] = useState(null);
  const [tracking, setTracking] = useState(null);
  const [connected, setConnected] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!orderId || !token) {
      setOrder(null);
      setTracking(null);
      setConnected(false);
      return;
    }

    let active = true;
    setLoading(true);
    setError('');

    orderApi
      .get(orderId)
      .then((data) => {
        if (active) setOrder(data);
      })
      .catch((err) => {
        if (active) setError(extractErrorMessage(err));
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    const url = `${API_BASE_URL}/api/orders/${encodeURIComponent(orderId)}/track?token=${encodeURIComponent(token)}`;
    const es = new EventSource(url);

    const handleTracking = (event) => {
      if (!active) return;
      try {
        const payload = JSON.parse(event.data);
        setTracking(payload);
        setConnected(true);
        setOrder((prev) =>
          prev
            ? {
                ...prev,
                status: payload.status || prev.status,
                riderId: payload.riderId !== undefined ? payload.riderId : prev.riderId
              }
            : prev
        );
      } catch {
        // ignore malformed event frames
      }
    };

    es.onopen = () => {
      if (active) setConnected(true);
    };
    es.addEventListener('tracking', handleTracking);
    es.onerror = () => {
      if (active) setConnected(false);
    };

    return () => {
      active = false;
      es.removeEventListener('tracking', handleTracking);
      es.close();
    };
  }, [orderId, token]);

  const refreshOrder = async () => {
    if (!orderId) return;
    try {
      const data = await orderApi.get(orderId);
      setOrder(data);
      setError('');
    } catch (err) {
      setError(extractErrorMessage(err));
    }
  };

  return { order, tracking, connected, loading, error, refreshOrder };
}
