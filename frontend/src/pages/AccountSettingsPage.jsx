import React, { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import authService from '../services/authService';
import { getAlertMonitorStatus } from '../services/alertService';
import AuthModal from '../components/AuthModal';
import PriceBadge from '../components/PriceBadge';
import { ROUTES } from '../utils/constants';

export const AccountSettingsPage = () => {
  const { isAuthenticated, user } = useAuth();
  const [prefs, setPrefs] = useState(null);
  const [monitorStatus, setMonitorStatus] = useState(null);
  const [loading, setLoading] = useState(true);
  const [authModalOpen, setAuthModalOpen] = useState(false);

  const [resending, setResending] = useState(false);
  const [savingPrefs, setSavingPrefs] = useState(false);
  const [statusMessage, setStatusMessage] = useState(null);
  const [errorMessage, setErrorMessage] = useState(null);

  const loadSettings = useCallback(async () => {
    if (!isAuthenticated) {
      setLoading(false);
      return;
    }
    setLoading(true);
    try {
      const [prefData, monData] = await Promise.all([
        authService.getAccountPreferences(),
        getAlertMonitorStatus().catch(() => null),
      ]);
      setPrefs(prefData);
      setMonitorStatus(monData);
    } catch (err) {
      setErrorMessage(err?.response?.data?.message || 'Unable to load account settings.');
    } finally {
      setLoading(false);
    }
  }, [isAuthenticated]);

  useEffect(() => {
    loadSettings();
  }, [loadSettings]);

  const handleResendVerification = async () => {
    setResending(true);
    setStatusMessage(null);
    setErrorMessage(null);
    try {
      const res = await authService.resendVerificationEmail();
      if (res?.emailDelivered) {
        setStatusMessage(res.message || 'Verification email sent.');
      } else {
        setErrorMessage(res?.message || 'Verification token generated, but email delivery is currently unavailable.');
      }
    } catch (err) {
      setErrorMessage(err?.response?.data?.message || 'Unable to send verification email.');
    } finally {
      setResending(false);
    }
  };

  const handleToggleEmailConsent = async () => {
    if (!prefs) return;
    setSavingPrefs(true);
    setStatusMessage(null);
    setErrorMessage(null);
    try {
      const updated = await authService.updateAccountPreferences({
        emailAlertsConsent: !prefs.emailAlertsConsent,
      });
      setPrefs((prev) => ({
        ...prev,
        emailAlertsConsent: Boolean(updated.emailAlertsConsent),
        emailVerified: Boolean(updated.emailVerified ?? prev.emailVerified),
      }));
      setStatusMessage(
        updated.emailAlertsConsent
          ? 'Email price-drop notifications enabled.'
          : 'Email price-drop notifications disabled.'
      );
    } catch (err) {
      setErrorMessage(err?.response?.data?.message || 'Unable to update email notification preference.');
    } finally {
      setSavingPrefs(false);
    }
  };

  const handleTogglePushConsent = async () => {
    if (!prefs) return;
    setSavingPrefs(true);
    setStatusMessage(null);
    setErrorMessage(null);
    try {
      const updated = await authService.updateAccountPreferences({
        pushAlertsConsent: !prefs.pushAlertsConsent,
      });
      setPrefs((prev) => ({
        ...prev,
        pushAlertsConsent: Boolean(updated.pushAlertsConsent),
      }));
      setStatusMessage('Push notification preference updated.');
    } catch (err) {
      setErrorMessage(err?.response?.data?.message || 'Unable to update push preference.');
    } finally {
      setSavingPrefs(false);
    }
  };

  const handleUnsubscribeAll = async () => {
    setSavingPrefs(true);
    setStatusMessage(null);
    setErrorMessage(null);
    try {
      const res = await authService.unsubscribeAllEmails();
      setPrefs((prev) => ({
        ...prev,
        emailAlertsConsent: false,
        pushAlertsConsent: false,
      }));
      setStatusMessage(res?.message || 'Unsubscribed from all email price alert notifications.');
    } catch (err) {
      setErrorMessage(err?.response?.data?.message || 'Failed to unsubscribe.');
    } finally {
      setSavingPrefs(false);
    }
  };

  if (!isAuthenticated) {
    return (
      <div className="max-w-3xl mx-auto px-4 py-16 text-center space-y-5">
        <div className="w-16 h-16 bg-indigo-50 text-indigo-600 rounded-3xl flex items-center justify-center mx-auto text-2xl">
          ⚙️
        </div>
        <h2 className="text-2xl font-bold text-slate-900">Sign In to Manage Account Settings</h2>
        <p className="text-sm text-slate-500">
          Verify your email address and control price-alert email consent and unsubscribe preferences.
        </p>
        <button
          type="button"
          onClick={() => setAuthModalOpen(true)}
          className="px-6 py-3 bg-indigo-600 hover:bg-indigo-700 text-white font-semibold text-sm rounded-xl shadow-md transition cursor-pointer"
        >
          Sign In / Create Account
        </button>
        <AuthModal isOpen={authModalOpen} onClose={() => setAuthModalOpen(false)} />
      </div>
    );
  }

  const isEmailVerified = Boolean(prefs?.emailVerified);
  const hasEmailConsent = Boolean(prefs?.emailAlertsConsent);
  const hasPushConsent = Boolean(prefs?.pushAlertsConsent);

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2 text-xs text-slate-500 mb-2">
            <Link to={ROUTES.HOME} className="hover:text-indigo-600">Home</Link>
            <span>/</span>
            <span className="text-indigo-600 font-medium">Account &amp; Notification Settings</span>
          </div>
          <h1 className="text-3xl font-extrabold text-slate-900 tracking-tight">
            Account &amp; Email Settings
          </h1>
          <p className="text-sm text-slate-500 mt-1">
            Signed in as <strong className="text-slate-800">{user?.name}</strong> ({prefs?.email || user?.email}).
          </p>
        </div>

        <Link
          to={ROUTES.ALERTS}
          className="px-4 py-2 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-800 text-xs font-bold transition"
        >
          Manage Price Alerts →
        </Link>
      </div>

      {statusMessage && (
        <div className="p-4 rounded-2xl bg-emerald-50 border border-emerald-200 text-emerald-800 text-xs sm:text-sm font-medium">
          {statusMessage}
        </div>
      )}

      {errorMessage && (
        <div className="p-4 rounded-2xl bg-amber-50 border border-amber-200 text-amber-900 text-xs sm:text-sm font-medium">
          {errorMessage}
        </div>
      )}

      {loading ? (
        <div className="bg-white rounded-2xl border border-slate-200 p-6 space-y-4 animate-pulse">
          <div className="h-12 bg-slate-100 rounded-xl" />
          <div className="h-24 bg-slate-100 rounded-xl" />
        </div>
      ) : (
        <div className="space-y-6">
          {/* Email Verification Section */}
          <section className="bg-white rounded-2xl border border-slate-200 p-6 shadow-2xs space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 className="text-lg font-bold text-slate-900">Email Verification</h2>
                <p className="text-xs text-slate-500 mt-0.5">
                  Verified email ownership is required before price-drop alert emails can be dispatched.
                </p>
              </div>
              <PriceBadge
                type={isEmailVerified ? 'cheapest' : 'neutral'}
                text={isEmailVerified ? 'Email Verified' : 'Unverified Email'}
              />
            </div>

            {!isEmailVerified && (
              <div className="flex flex-wrap items-center justify-between gap-3 pt-2 border-t border-slate-100">
                <p className="text-xs text-slate-600 max-w-lg">
                  {monitorStatus?.emailDeliveryConfigured
                    ? 'Click below to send a single-use verification link (valid for 24 hours) to your registered email.'
                    : 'SMTP delivery is not configured yet on this server; requesting verification still issues a single-use token boundary and honestly reports delivery status.'}
                </p>
                <button
                  type="button"
                  disabled={resending}
                  onClick={handleResendVerification}
                  className="px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold transition disabled:opacity-50 cursor-pointer"
                >
                  {resending ? 'Sending...' : 'Resend Verification Email'}
                </button>
              </div>
            )}
          </section>

          {/* Notification Preferences Section */}
          <section className="bg-white rounded-2xl border border-slate-200 p-6 shadow-2xs space-y-5">
            <div>
              <h2 className="text-lg font-bold text-slate-900">Alert Notification Preferences</h2>
              <p className="text-xs text-slate-500 mt-0.5">
                Notifications are sent only when both explicit user consent and verified email ownership are present.
              </p>
            </div>

            <div className="divide-y divide-slate-100">
              <div className="py-4 flex flex-wrap items-center justify-between gap-4">
                <div>
                  <div className="font-bold text-sm text-slate-900">Email Price-Drop Alerts</div>
                  <p className="text-xs text-slate-500 mt-0.5">
                    {!isEmailVerified
                      ? 'Verify your email address before enabling email notifications.'
                      : monitorStatus?.emailDeliveryConfigured
                        ? 'Receive an email when a verified VERIFIED_LIVE offer reaches your target price.'
                        : 'Preference saved to your account. Live emails require SMTP & live retailer credentials.'}
                  </p>
                </div>
                <button
                  type="button"
                  disabled={savingPrefs || (!isEmailVerified && !hasEmailConsent)}
                  onClick={handleToggleEmailConsent}
                  className={`px-4 py-2 rounded-xl text-xs font-bold transition cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed ${
                    hasEmailConsent
                      ? 'bg-emerald-50 text-emerald-700 border border-emerald-200 hover:bg-emerald-100'
                      : 'bg-indigo-600 text-white hover:bg-indigo-700'
                  }`}
                >
                  {hasEmailConsent ? 'Disable Email Notifications' : 'Enable Email Notifications'}
                </button>
              </div>

              <div className="py-4 flex flex-wrap items-center justify-between gap-4">
                <div>
                  <div className="font-bold text-sm text-slate-900">Push Notifications (Future Channel)</div>
                  <p className="text-xs text-slate-500 mt-0.5">
                    Push notifications are not active yet; your opt-in preference is persisted for future delivery.
                  </p>
                </div>
                <button
                  type="button"
                  disabled={savingPrefs}
                  onClick={handleTogglePushConsent}
                  className={`px-4 py-2 rounded-xl text-xs font-bold transition cursor-pointer disabled:opacity-50 ${
                    hasPushConsent
                      ? 'bg-indigo-50 text-indigo-700 border border-indigo-200 hover:bg-indigo-100'
                      : 'bg-slate-100 text-slate-700 hover:bg-slate-200'
                  }`}
                >
                  {hasPushConsent ? 'Disable Push Preference' : 'Enable Push Preference'}
                </button>
              </div>
            </div>

            <div className="pt-4 border-t border-slate-100 flex flex-wrap items-center justify-between gap-3">
              <span className="text-xs text-slate-500">
                Opt out of all automated alert emails at any time:
              </span>
              <button
                type="button"
                disabled={savingPrefs}
                onClick={handleUnsubscribeAll}
                className="px-4 py-2 rounded-xl border border-rose-200 text-rose-700 bg-rose-50 hover:bg-rose-100 text-xs font-bold transition cursor-pointer"
              >
                Unsubscribe from All Emails
              </button>
            </div>
          </section>
        </div>
      )}
    </div>
  );
};

export default AccountSettingsPage;
