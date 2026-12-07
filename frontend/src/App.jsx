import React from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import { AppProvider } from './context/AppContext';
import { AuthProvider } from './context/AuthContext';
import MainLayout from './layouts/MainLayout';
import HomePage from './pages/HomePage';
import CompareLandingPage from './pages/CompareLandingPage';
import ShoppingPage from './pages/ShoppingPage';
import SmartphonesPage from './pages/SmartphonesPage';
import LaptopsPage from './pages/LaptopsPage';
import SmartCartPage from './pages/SmartCartPage';
import FlightsPage from './pages/FlightsPage';
import TrainsPage from './pages/TrainsPage';
import RidesPage from './pages/RidesPage';
import AlertsPage from './pages/AlertsPage';
import AccountSettingsPage from './pages/AccountSettingsPage';
import VerifyEmailPage from './pages/VerifyEmailPage';
import SavedPage from './pages/SavedPage';
import DashboardPage from './pages/DashboardPage';
import HistoryPage from './pages/HistoryPage';
import NotificationsPage from './pages/NotificationsPage';
import SavingsDashboardPage from './pages/SavingsDashboardPage';
import SmartJourneyPage from './pages/SmartJourneyPage';
import BudgetAssistantPage from './pages/BudgetAssistantPage';
import DecisionEnginePage from './pages/DecisionEnginePage';
import NotFoundPage from './pages/NotFoundPage';
import { ROUTES } from './utils/constants';
import PriceHistoryPage from './pages/PriceHistoryPage';
import ProductDetailsPage from './pages/ProductDetailsPage';
import ScrollToTop from './components/ScrollToTop';
import ErrorBoundary from './components/ErrorBoundary';

function App() {
  return (
    <AuthProvider>
      <AppProvider>
        <BrowserRouter>
          <ScrollToTop />
          <ErrorBoundary>
            <Routes>
              <Route path={ROUTES.HOME} element={<MainLayout />}>
                <Route index element={<HomePage />} />
                <Route path="compare" element={<CompareLandingPage />} />
                <Route path="shopping" element={<ShoppingPage />} />
                <Route path="smartphones" element={<SmartphonesPage />} />
                <Route path="laptops" element={<LaptopsPage />} />
                <Route path="search" element={<ShoppingPage />} />
                <Route path="products/:productId" element={<ProductDetailsPage />} />
                <Route path="smart-cart" element={<SmartCartPage />} />
                <Route path="smart-journey" element={<SmartJourneyPage />} />
                <Route path="budget" element={<BudgetAssistantPage />} />
                <Route path="decision-engine" element={<DecisionEnginePage />} />
                <Route path="flights" element={<FlightsPage />} />
                <Route path="trains" element={<TrainsPage />} />
                <Route path="rides" element={<RidesPage />} />
                <Route path="alerts" element={<AlertsPage />} />
                <Route path="settings" element={<AccountSettingsPage />} />
                <Route path="verify-email" element={<VerifyEmailPage />} />
                <Route path="saved" element={<SavedPage />} />
                <Route path="dashboard" element={<DashboardPage />} />
                <Route path="savings" element={<SavingsDashboardPage />} />
                <Route path="history" element={<HistoryPage />} />
                <Route path="notifications" element={<NotificationsPage />} />
                <Route path="price-history/:productId" element={<PriceHistoryPage />} />
                <Route path="*" element={<NotFoundPage />} />
              </Route>
            </Routes>
          </ErrorBoundary>
        </BrowserRouter>
      </AppProvider>
    </AuthProvider>
  );
}

export default App;
