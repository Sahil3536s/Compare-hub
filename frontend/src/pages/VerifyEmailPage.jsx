import React, { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import authService from '../services/authService';
import { ROUTES } from '../utils/constants';

export const VerifyEmailPage = () => {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token');
  const unsubscribeToken = searchParams.get('unsubscribe');

  const isUnsubscribeFlow = Boolean(unsubscribeToken);

  const [status, setStatus] = useState('idle'); // idle | loading | success | error
  const [message, setMessage] = useState('');

  useEffect(() => {
    if (unsubscribeToken) {
      setStatus('idle');
      setMessage('Please confirm below to unsubscribe from CompareHub price-alert emails. Opening this link alone does not change your preferences.');
    } else if (token) {
      setStatus('idle');
      setMessage('Click the button below to confirm and verify your CompareHub email address.');
    } else {
      setStatus('error');
      setMessage('No verification token was provided.');
    }
  }, [token, unsubscribeToken]);

  const handleConfirmUnsubscribe = async () => {
    if (!unsubscribeToken) return;
    setStatus('loading');
    setMessage('Updating your notification preferences...');
    try {
      const res = await authService.unsubscribeWithToken(unsubscribeToken);
      setStatus('success');
      setMessage(res?.message || 'You have been unsubscribed from CompareHub price alert emails.');
    } catch (err) {
      setStatus('error');
      setMessage(err?.response?.data?.message || 'Invalid or expired unsubscribe link.');
    }
  };

  const handleConfirmVerification = async () => {
    if (!token) return;
    setStatus('loading');
    setMessage('Verifying your email address...');
    try {
      const res = await authService.verifyEmailToken(token);
      setStatus('success');
      setMessage(res?.message || 'Email address verified successfully.');
    } catch (err) {
      setStatus('error');
      setMessage(err?.response?.data?.message || 'Verification failed. The token may be invalid, expired, or already used.');
    }
  };

  return (
    <div className="max-w-xl mx-auto px-4 py-16">
      <div className="bg-white rounded-3xl border border-slate-200 p-8 text-center shadow-sm space-y-5">
        <div className="text-4xl">
          {status === 'loading' ? '⏳' : status === 'success' ? '✅' : status === 'error' ? '⚠️' : isUnsubscribeFlow ? '🔕' : '✉️'}
        </div>
        <h1 className="text-2xl font-black text-slate-900">
          {isUnsubscribeFlow ? 'Email Unsubscribe' : 'Email Verification'}
        </h1>
        <p className="text-sm text-slate-600 leading-relaxed">{message}</p>

        {status === 'idle' && isUnsubscribeFlow && (
          <div className="pt-1 flex flex-wrap justify-center gap-3">
            <button
              type="button"
              onClick={handleConfirmUnsubscribe}
              className="px-5 py-2.5 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-xs font-bold transition cursor-pointer"
            >
              Confirm Unsubscribe
            </button>
            <Link
              to={ROUTES.SETTINGS}
              className="px-5 py-2.5 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-800 text-xs font-bold transition"
            >
              Keep Preferences
            </Link>
          </div>
        )}

        {status === 'idle' && !isUnsubscribeFlow && token && (
          <div className="pt-1 flex justify-center">
            <button
              type="button"
              onClick={handleConfirmVerification}
              className="px-6 py-2.5 rounded-xl bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold transition cursor-pointer"
            >
              Verify Email Address
            </button>
          </div>
        )}

        {(status === 'success' || status === 'error') && (
          <div className="pt-2 flex flex-wrap justify-center gap-3">
            <Link
              to={ROUTES.SETTINGS}
              className="px-5 py-2.5 rounded-xl bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold transition"
            >
              Account Settings
            </Link>
            <Link
              to={ROUTES.ALERTS}
              className="px-5 py-2.5 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-800 text-xs font-bold transition"
            >
              Price Alerts
            </Link>
          </div>
        )}
      </div>
    </div>
  );
};

export default VerifyEmailPage;
