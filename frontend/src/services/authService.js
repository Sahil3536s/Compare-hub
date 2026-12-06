import apiClient from './api';

export const register = async (name, email, password) => {
  const response = await apiClient.post('/auth/register', {
    name,
    email,
    password,
  });
  return response.data;
};

export const login = async (email, password) => {
  const response = await apiClient.post('/auth/login', {
    email,
    password,
  });
  return response.data;
};

export const getMe = async () => {
  const response = await apiClient.get('/auth/me');
  return response.data;
};

export const resendVerificationEmail = async () => {
  const response = await apiClient.post('/auth/verify-email/resend');
  return response.data;
};

export const verifyEmailToken = async (token) => {
  const response = await apiClient.post('/auth/verify-email', { token });
  return response.data;
};

export const getAccountPreferences = async () => {
  const response = await apiClient.get('/auth/preferences');
  return response.data;
};

export const updateAccountPreferences = async ({ emailAlertsConsent, pushAlertsConsent }) => {
  const response = await apiClient.patch('/auth/preferences', {
    emailAlertsConsent,
    pushAlertsConsent,
  });
  return response.data;
};

export const unsubscribeAllEmails = async () => {
  const response = await apiClient.post('/auth/preferences/unsubscribe');
  return response.data;
};

export const unsubscribeWithToken = async (token) => {
  const response = await apiClient.post('/auth/unsubscribe', { token });
  return response.data;
};

export default {
  register,
  login,
  getMe,
  resendVerificationEmail,
  verifyEmailToken,
  getAccountPreferences,
  updateAccountPreferences,
  unsubscribeAllEmails,
  unsubscribeWithToken,
};
