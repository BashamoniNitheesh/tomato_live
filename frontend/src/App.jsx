import React, { useState } from 'react';
import { AuthProvider, useAuth } from './context/AuthContext';
import Navbar from './components/Navbar';
import LandingPage from './pages/LandingPage';
import { LoginPage, RegisterPage } from './pages/AuthPages';
import OrderPlacementPage from './pages/OrderPlacementPage';
import OrderTrackingPage from './pages/OrderTrackingPage';
import CustomerDashboard from './pages/CustomerDashboard';
import RestaurantDashboard from './pages/RestaurantDashboard';
import RiderDashboard from './pages/RiderDashboard';
import AdminDashboard from './pages/AdminDashboard';

function TomatoApp() {
  const { user, checking } = useAuth();
  const [route, setRoute] = useState('landing');
  const [selectedRestaurantId, setSelectedRestaurantId] = useState('');
  const [trackedOrderId, setTrackedOrderId] = useState('');

  const handleTrackOrder = (orderId) => {
    setTrackedOrderId(orderId);
    setRoute('track');
  };

  if (checking) {
    return (
      <div className="app-shell">
        <main className="main-content">
          <div className="card">Restoring Tomato Live session...</div>
        </main>
      </div>
    );
  }

  return (
    <div className="app-shell">
      <Navbar route={route} navigate={setRoute} />

      <main className="main-content">
        {route === 'landing' && (
          <LandingPage
            navigate={setRoute}
            onSelectRestaurant={(id) => setSelectedRestaurantId(id)}
          />
        )}
        {route === 'login' && <LoginPage navigate={setRoute} />}
        {route === 'register' && <RegisterPage navigate={setRoute} />}

        {route === 'customer' && (user?.role === 'CUSTOMER' ? (
          <CustomerDashboard navigate={setRoute} onTrackOrder={handleTrackOrder} />
        ) : (
          <LoginPage navigate={setRoute} />
        ))}

        {route === 'place-order' && (user?.role === 'CUSTOMER' ? (
          <OrderPlacementPage
            initialRestaurantId={selectedRestaurantId}
            onOrderCreated={handleTrackOrder}
          />
        ) : (
          <LoginPage navigate={setRoute} />
        ))}

        {route === 'track' && (user ? (
          <OrderTrackingPage orderId={trackedOrderId} />
        ) : (
          <LoginPage navigate={setRoute} />
        ))}

        {route === 'restaurant' && (user?.role === 'RESTAURANT' ? (
          <RestaurantDashboard />
        ) : (
          <LoginPage navigate={setRoute} />
        ))}

        {route === 'rider' && (user?.role === 'RIDER' ? (
          <RiderDashboard />
        ) : (
          <LoginPage navigate={setRoute} />
        ))}

        {route === 'admin' && (user?.role === 'ADMIN' ? (
          <AdminDashboard onTrackOrder={handleTrackOrder} />
        ) : (
          <LoginPage navigate={setRoute} />
        ))}
      </main>

      <footer className="footer">
        <strong>© {new Date().getFullYear()} TOMATO LIVE</strong>
        <span>Real-time Food Delivery Dispatch &amp; Rider Tracking Platform</span>
      </footer>
    </div>
  );
}

export default function App() {
  return (
    <AuthProvider>
      <TomatoApp />
    </AuthProvider>
  );
}
