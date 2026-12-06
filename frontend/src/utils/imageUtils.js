const UNRELIABLE_IMAGE_HOSTS = [
  'images.unsplash.com',
  'unsplash.com',
  'dummyjson.com',
  'cdn.dummyjson.com',
];

/**
 * Validates that a product image URL is HTTP(S) and not from a generic stock/demo host.
 */
export const isReliableProductImageUrl = (url) => {
  if (typeof url !== 'string') return false;
  const trimmed = url.trim();
  if (!/^https?:\/\//i.test(trimmed)) return false;
  try {
    const parsed = new URL(trimmed);
    const host = parsed.hostname.toLowerCase();
    return !UNRELIABLE_IMAGE_HOSTS.some((bad) => host === bad || host.endsWith(`.${bad}`));
  } catch {
    return false;
  }
};

export const getCategoryPlaceholderEmoji = (category) => {
  const lower = (category || '').toLowerCase();
  if (lower.includes('smartphone') || lower.includes('phone')) return '📱';
  if (lower.includes('laptop')) return '💻';
  return '📦';
};
