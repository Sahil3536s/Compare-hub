import React, { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import {
  getPriceAlerts,
  getAlertMonitorStatus,
  updateAlertNotificationPreferences,
  deletePriceAlert,
  togglePriceAlertStatus,
} from '../services/alertService';
import PriceBadge from '../components/PriceBadge';
import AuthModal from '../components/AuthModal';

const formatTimestamp = (ts) => {
  if (!ts) return 'Not checked yet';
  try {
    return new Date(ts).toLocaleString('en-IN', {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
  } catch {
    return String(ts);
  }
};

const getNotificationBadgeStyle = (status) => {
  switch (status) {
    case 'SENT':
      return { type: 'cheapest', label: 'Notification Sent' };
    case 'SKIPPED_NO_CONSENT':
      return { type: 'neutral', label: 'Skipped (No Consent)' };
    case 'SKIPPED_UNVERIFIED_EMAIL':
      return { type: 'neutral', label: 'Skipped (Unverified Email)' };
    case 'FAILED':
      return { type: 'danger', label: 'Delivery Failed' };
    default:
      return { type: 'neutral', label: 'Pending Trigger' };
  }
};

const getAlertStatusBadge = (alert) => {
  if (!alert.active || alert.alertStatus === 'PAUSED') {
    return { type: 'neutral', label: 'Paused' };
  }
  if (alert.alertStatus === 'TRIGGERED') {
    return { type: 'cheapest', label: 'Triggered' };
  }
  return { type: 'info', label: 'Active Monitor' };
};

export const AlertsPage = () => {
  const { isAuthenticated, user } = useAuth();
  const [alerts, setAlerts] = useState([]);
  const [monitorStatus, setMonitorStatus] = useState(null);
  const [loading, setLoading] = useState(true);
  const [authModalOpen, setAuthModalOpen] = useState(false);
  const [actionError, setActionError] = useState(null);
  const [expandedHistoryIds, setExpandedHistoryIds] = useState({});
  const [updatingConsent, setUpdatingConsent] = useState(false);

  const loadAlertsAndStatus = useCallback(async () => {
    try {
      const statusPromise = getAlertMonitorStatus().catch(() => null);
      if (!isAuthenticated) {
        const status = await statusPromise;
        setMonitorStatus(status);
        setLoading(false);
        return;
      }

      setLoading(true);
      const [data, status] = await Promise.all([
        getPriceAlerts(),
        statusPromise,
      ]);
      setAlerts(Array.isArray(data) ? data : []);
      setMonitorStatus(status);
    } catch (err) {
      console.error('Failed to load user price alerts:', err);
    } finally {
      setLoading(false);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    loadAlertsAndStatus();
  }, [loadAlertsAndStatus]);

  const handleDelete = async (id) => {
    setActionError(null);
    try {
      await deletePriceAlert(id);
      setAlerts((prev) => prev.filter((a) => a.id !== id));
    } catch (err) {
      console.error('Failed to delete alert:', err);
      setActionError('Unable to delete alert. Please try again.');
    }
  };

  const handleToggleActive = async (id, currentActive) => {
    setActionError(null);
    try {
      await togglePriceAlertStatus(id, !currentActive);
      setAlerts((prev) =>
        prev.map((a) =>
          a.id === id
            ? {
                ...a,
                active: !currentActive,
                alertStatus: !currentActive ? 'ACTIVE' : 'PAUSED',
              }
            : a
        )
      );
    } catch (err) {
      console.error('Failed to toggle alert status:', err);
      setActionError('Unable to update alert status.');
    }
  };

  const handleToggleEmailConsent = async () => {
    const currentConsent = Boolean(alerts[0]?.emailAlertsConsent);
    setUpdatingConsent(true);
    setActionError(null);
    try {
      const updated = await updateAlertNotificationPreferences({
        emailAlertsConsent: !currentConsent,
      });
      setAlerts((prev) =>
        prev.map((a) => ({
          ...a,
          emailAlertsConsent: Boolean(updated?.emailAlertsConsent),
        }))
      );
    } catch (err) {
      console.error('Failed to update email consent:', err);
      setActionError('Unable to update notification consent preference.');
    } finally {
      setUpdatingConsent(false);
    }
  };

  const toggleHistory = (id) => {
    setExpandedHistoryIds((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  if (!isAuthenticated) {
    return (
      <div className="max-w-4xl mx-auto px-4 py-16 text-center space-y-6">
        <div className="w-16 h-16 bg-indigo-50 text-indigo-600 rounded-3xl flex items-center justify-center mx-auto text-2xl shadow-xs">
          🔔
        </div>
        <div className="space-y-2 max-w-md mx-auto">
          <h2 className="text-2xl font-bold text-slate-900">Sign In to Manage Price Alerts</h2>
          <p className="text-sm text-slate-500">
            Save target prices on CompareHub products and receive verified price-drop notifications once live retailer feeds are connected.
          </p>
        </div>
        <button
          onClick={() => setAuthModalOpen(true)}
          className="inline-flex items-center gap-2 px-6 py-3 bg-indigo-600 hover:bg-indigo-700 text-white font-semibold text-sm rounded-xl shadow-md transition cursor-pointer"
        >
          <span>Sign In / Create Account</span>
          <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M14 5l7 7m0 0l-7 7m7-7H3" />
          </svg>
        </button>

        <AuthModal isOpen={authModalOpen} onClose={() => setAuthModalOpen(false)} />
      </div>
    );
  }

  const emailConsentGranted = Boolean(alerts[0]?.emailAlertsConsent);
  const emailVerified = Boolean(alerts[0]?.emailVerified);

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div>
        <div className="flex items-center gap-2 text-xs text-slate-500 mb-2">
          <span>Home</span>
          <span>/</span>
          <span className="text-indigo-600 font-medium">Price Alerts</span>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-3xl sm:text-4xl font-extrabold text-slate-900 tracking-tight">
              Price Drop Alerts
            </h1>
            <p className="text-sm text-slate-500 mt-1">
              Scheduled price monitors for <strong className="text-slate-800">{user?.name}</strong> ({user?.email}).
            </p>
          </div>
          <Link
            to="/settings"
            className="px-4 py-2 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-800 text-xs font-bold transition"
          >
            Account &amp; Email Settings →
          </Link>
        </div>
      </div>

      {/* Retailer & Monitor Availability Banner */}
      {monitorStatus && !monitorStatus.liveRetailerAvailable && (
        <div className="p-4 rounded-2xl bg-amber-50 border border-amber-200 text-amber-900 text-xs sm:text-sm space-y-1">
          <div className="font-bold flex items-center gap-2">
            <span>⚠️</span>
            <span>No Live Retailer Provider Configured</span>
          </div>
          <p className="text-amber-800 leading-relaxed">
            {monitorStatus.blockerMessage ||
              'Live Indian retailer APIs are currently unavailable. Scheduled evaluations only trigger from verified retailer offers.'}
          </p>
        </div>
      )}

      {monitorStatus && monitorStatus.liveRetailerAvailable && (
        <div className="p-4 rounded-2xl bg-emerald-50 border border-emerald-200 text-emerald-900 text-xs sm:text-sm flex flex-wrap items-center justify-between gap-2">
          <div>
            <span className="font-bold">✓ Live Automated Monitoring Active</span>
            <span className="ml-2 text-emerald-700">
              Providers: {(monitorStatus.configuredProviders || []).join(', ')}
            </span>
          </div>
          <span className="text-xs text-emerald-700">
            Last run: {formatTimestamp(monitorStatus.lastCheckedAt)}
          </span>
        </div>
      )}

      {/* Email Consent & Delivery Readiness Card */}
      {alerts.length > 0 && (
        <div className="bg-white rounded-2xl border border-slate-200 p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4 shadow-2xs">
          <div className="space-y-1">
            <div className="text-xs font-bold text-slate-900 uppercase tracking-wider">
              Notification Preferences
            </div>
            <div className="flex flex-wrap items-center gap-2 text-xs text-slate-600">
              <span>
                Email status:{' '}
                <strong className={emailVerified ? 'text-emerald-700' : 'text-amber-700'}>
                  {emailVerified ? 'Verified' : 'Unverified'}
                </strong>
              </span>
              <span>•</span>
              <span>
                Email alerts:{' '}
                <strong className={emailConsentGranted ? 'text-emerald-700' : 'text-slate-700'}>
                  {emailConsentGranted ? 'Opted In' : 'Opted Out'}
                </strong>
              </span>
              {monitorStatus && !monitorStatus.emailDeliveryConfigured && (
                <>
                  <span>•</span>
                  <span className="text-amber-700 font-medium">SMTP transport unconfigured</span>
                </>
              )}
            </div>
          </div>

          <button
            type="button"
            disabled={updatingConsent}
            onClick={handleToggleEmailConsent}
            className={`px-4 py-2 rounded-xl text-xs font-bold transition cursor-pointer shrink-0 ${
              emailConsentGranted
                ? 'bg-emerald-50 text-emerald-700 border border-emerald-200 hover:bg-emerald-100'
                : 'bg-indigo-600 text-white hover:bg-indigo-700'
            }`}
          >
            {emailConsentGranted ? 'Disable Email Consent' : 'Enable Email Alerts Consent'}
          </button>
        </div>
      )}

      {actionError && (
        <div className="p-4 bg-rose-50 border border-rose-200 text-rose-700 text-xs rounded-xl">
          {actionError}
        </div>
      )}

      {loading ? (
        <div className="bg-white rounded-2xl border border-slate-200 p-6 space-y-4 animate-pulse">
          {[1, 2, 3].map((i) => (
            <div key={i} className="h-16 bg-slate-100 rounded-xl"></div>
          ))}
        </div>
      ) : alerts.length === 0 ? (
        <div className="bg-white rounded-3xl border border-slate-200 p-12 text-center space-y-4 shadow-xs">
          <div className="w-16 h-16 bg-indigo-50 text-indigo-600 rounded-3xl flex items-center justify-center mx-auto text-2xl">
            🔔
          </div>
          <div className="space-y-1.5 max-w-sm mx-auto">
            <h3 className="text-lg font-bold text-slate-900">No Price Alerts Active</h3>
            <p className="text-xs text-slate-500 leading-relaxed">
              You haven&apos;t set any price monitors yet. Browse products in Compare and click &ldquo;Price Alert&rdquo; to set a target price.
            </p>
          </div>
          <div className="pt-2">
            <Link
              to="/compare"
              className="inline-flex items-center gap-2 px-5 py-2.5 bg-indigo-600 hover:bg-indigo-700 text-white font-bold text-xs rounded-xl shadow-xs transition"
            >
              <span>Explore Products to Track</span>
              <span>→</span>
            </Link>
          </div>
        </div>
      ) : (
        <div className="bg-white rounded-2xl border border-slate-200 shadow-xs divide-y divide-slate-100">
          {alerts.map((alert) => {
            const statusBadge = getAlertStatusBadge(alert);
            const notifBadge = getNotificationBadgeStyle(alert.notificationStatus);
            const historyList = Array.isArray(alert.history) ? alert.history : [];
            const isHistoryOpen = Boolean(expandedHistoryIds[alert.id]);

            return (
              <div key={alert.id} className="p-5 space-y-4">
                <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4">
                  <div className="space-y-2 min-w-0">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="text-xs font-bold text-indigo-600 uppercase">
                        🛍️ Product Alert
                      </span>
                      <PriceBadge type={statusBadge.type} text={statusBadge.label} />
                      <PriceBadge type={notifBadge.type} text={notifBadge.label} />
                    </div>

                    <h3 className="font-bold text-base text-slate-900">
                      <Link to={`/products/${alert.productId}`} className="hover:text-indigo-600 transition">
                        {alert.productName || alert.title || `Product #${alert.productId}`}
                      </Link>
                    </h3>

                    <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-2 text-xs text-slate-600 pt-1">
                      <div>
                        <span className="text-slate-400 block">Target Price</span>
                        <strong className="text-slate-900 font-mono">
                          ₹{Number(alert.targetPrice || 0).toLocaleString('en-IN')}
                        </strong>
                      </div>

                      <div>
                        <span className="text-slate-400 block">Last Checked</span>
                        <strong className="text-slate-800">{formatTimestamp(alert.lastCheckedAt)}</strong>
                        {alert.lastCheckedPrice != null && (
                          <span className="block font-mono text-[11px] text-slate-500">
                            Observed: ₹{Number(alert.lastCheckedPrice).toLocaleString('en-IN')}
                          </span>
                        )}
                      </div>

                      <div>
                        <span className="text-slate-400 block">Last Triggered Price</span>
                        {alert.triggeredPrice != null ? (
                          <div>
                            <strong className="text-emerald-700 font-mono">
                              ₹{Number(alert.triggeredPrice).toLocaleString('en-IN')}
                            </strong>
                            {alert.triggeredMerchant && (
                              <span className="text-slate-500"> on {alert.triggeredMerchant}</span>
                            )}
                            {alert.triggeredProductUrl && (
                              <a
                                href={alert.triggeredProductUrl}
                                target="_blank"
                                rel="noopener noreferrer"
                                className="block text-indigo-600 font-semibold hover:underline mt-0.5"
                              >
                                View Offer ↗
                              </a>
                            )}
                          </div>
                        ) : (
                          <span className="text-slate-500">Not triggered yet</span>
                        )}
                      </div>

                      <div>
                        <span className="text-slate-400 block">Notification Status</span>
                        <strong className="text-slate-800">{alert.notificationStatus || 'PENDING'}</strong>
                        {alert.notificationError && (
                          <span className="block text-[11px] text-amber-700 line-clamp-2">
                            {alert.notificationError}
                          </span>
                        )}
                      </div>
                    </div>
                  </div>

                  <div className="flex items-center gap-2 self-start shrink-0">
                    {historyList.length > 0 && (
                      <button
                        type="button"
                        onClick={() => toggleHistory(alert.id)}
                        className="px-3 py-1.5 text-xs font-semibold text-indigo-600 hover:bg-indigo-50 rounded-lg transition cursor-pointer"
                      >
                        {isHistoryOpen ? 'Hide History' : `History (${historyList.length})`}
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => handleToggleActive(alert.id, alert.active)}
                      className="px-3 py-1.5 text-xs font-semibold text-slate-700 bg-slate-100 hover:bg-slate-200 rounded-lg transition cursor-pointer"
                    >
                      {alert.active ? 'Disable' : 'Enable'}
                    </button>
                    <button
                      type="button"
                      onClick={() => handleDelete(alert.id)}
                      className="px-3 py-1.5 text-xs font-semibold text-rose-600 hover:bg-rose-50 rounded-lg transition cursor-pointer"
                    >
                      Delete
                    </button>
                  </div>
                </div>

                {/* Alert Evaluation & Notification History */}
                {isHistoryOpen && historyList.length > 0 && (
                  <div className="mt-3 pt-3 border-t border-slate-100 space-y-2">
                    <div className="text-[11px] font-bold text-slate-500 uppercase tracking-wider">
                      Alert History
                    </div>
                    <div className="space-y-1.5">
                      {historyList.map((ev, idx) => (
                        <div
                          key={ev.id || idx}
                          className="text-xs bg-slate-50 border border-slate-100 rounded-xl px-3 py-2 flex flex-wrap items-center justify-between gap-2"
                        >
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-bold text-slate-800">{ev.eventType}</span>
                            {ev.deliveryStatus && (
                              <span className="px-2 py-0.5 rounded bg-white border border-slate-200 text-[10px] font-semibold text-slate-600">
                                {ev.deliveryStatus}
                              </span>
                            )}
                            {ev.observedPrice != null && (
                              <span className="font-mono font-bold text-slate-900">
                                ₹{Number(ev.observedPrice).toLocaleString('en-IN')}
                              </span>
                            )}
                            <span className="text-slate-600">{ev.message}</span>
                          </div>
                          <span className="text-[11px] text-slate-400">
                            {formatTimestamp(ev.createdAt)}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

export default AlertsPage;
