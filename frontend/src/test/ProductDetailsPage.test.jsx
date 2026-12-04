import React from 'react';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import CanonicalProductCard from '../components/shopping/CanonicalProductCard';
import ProductDetailsPage from '../pages/ProductDetailsPage';
import { createPriceAlert } from '../services/alertService';
import * as productService from '../services/productService';

vi.mock('../services/productService');
vi.mock('../services/alertService', () => ({
  createPriceAlert: vi.fn().mockResolvedValue({ id: 1, active: true }),
}));
vi.mock('../services/savedService', () => ({
  saveProduct: vi.fn().mockResolvedValue({ id: 1 }),
}));
vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ isAuthenticated: true, user: { id: 1, name: 'Test User' } }),
}));

vi.mock('chart.js', () => ({
  Chart: { register: vi.fn() },
  CategoryScale: vi.fn(),
  LinearScale: vi.fn(),
  PointElement: vi.fn(),
  LineElement: vi.fn(),
  Title: vi.fn(),
  Tooltip: vi.fn(),
  Legend: vi.fn(),
  Filler: vi.fn(),
}));

// Mock react-chartjs-2 Line component
vi.mock('react-chartjs-2', () => ({
  Line: () => <div data-testid="mock-price-line-chart">Line Chart</div>,
}));

describe('CanonicalProductCard Component', () => {
  const mockGroup = {
    productId: 101,
    canonicalTitle: 'Samsung Galaxy S24 Ultra 256GB',
    brand: 'Samsung',
    category: 'Smartphones',
    lowestPrice: 119999,
    highestPrice: 129999,
    priceSpread: 10000,
    cheapestMerchant: 'Amazon',
    rating: 4.7,
    reviewCount: 1540,
    offers: [
      { merchant: 'Amazon', price: 119999, live: true, dataSource: 'LIVE' },
      { merchant: 'Flipkart', price: 124999, live: true, dataSource: 'LIVE' },
      { merchant: 'Croma', price: 129999, live: true, dataSource: 'LIVE' },
    ],
  };

  it('renders canonical title, store count, lowest price, and savings badge', () => {
    render(
      <MemoryRouter>
        <CanonicalProductCard product={mockGroup} />
      </MemoryRouter>
    );

    expect(screen.getByText('Samsung Galaxy S24 Ultra 256GB')).toBeInTheDocument();
    expect(screen.getByText('3 Stores')).toBeInTheDocument();
    expect(screen.getByText('₹1,19,999')).toBeInTheDocument();
    expect(screen.getByText(/Save up to ₹10,000/)).toBeInTheDocument();
    expect(screen.getByText(/Compare Prices & Trends/i)).toBeInTheDocument();
  });
});

describe('ProductDetailsPage Component', () => {
  const mockDetail = {
    id: 101,
    name: 'Samsung Galaxy S24 Ultra 256GB',
    brand: 'Samsung',
    category: 'Smartphones',
    imageUrl: 'https://example.com/s24.png',
    rating: 4.7,
    reviewCount: 1540,
    currentLowestPrice: 119999,
    cheapestMerchant: 'Amazon',
    priceMeter: {
      status: 'CALCULATED',
      classification: 'EXCELLENT_DEAL',
      classificationLabel: 'Excellent Deal',
      hasSufficientData: true,
      score: 95,
      currentPrice: 119999,
      historicalMinimum: 119999,
      historicalLowest: 119999,
      historicalAverage: 128500,
      historicalMaximum: 134999,
      historicalHighest: 134999,
      percentDifferenceFromAverage: -6.6,
      differencePercentage: -6.6,
      differenceFromAvg: -8501,
      advice: 'Current price is at its 90-day lowest. Excellent time to purchase.',
      summaryText: 'Current price is at its 90-day lowest. Excellent time to purchase.',
      percentile: 5,
    },
    offers: [
      {
        id: 1,
        merchant: 'Amazon',
        price: 119999,
        originalPrice: 134999,
        deliveryText: 'Free 1-Day Delivery',
        inStock: true,
        rating: 4.8,
        productUrl: 'https://amazon.in/s24',
        live: true,
        dataSource: 'LIVE',
      },
      {
        id: 2,
        merchant: 'Flipkart',
        price: 124999,
        originalPrice: 134999,
        deliveryText: 'Delivery in 2 days',
        inStock: true,
        rating: 4.6,
        productUrl: 'https://flipkart.com/s24',
        live: true,
        dataSource: 'LIVE',
      },
    ],
    priceHistory: {
      productId: 101,
      period: '90D',
      pricePoints: [
        { date: '2026-08-01', price: 134999, merchant: 'Amazon' },
        { date: '2026-08-15', price: 129999, merchant: 'Flipkart' },
        { date: '2026-09-01', price: 119999, merchant: 'Amazon' },
      ],
    },
    specifications: {
      Brand: 'Samsung',
      Model: 'Galaxy S24 Ultra',
      Storage: '256GB',
      RAM: '12GB',
    },
    mlPrediction: {
      predictedPrice: 119500,
      predictedTrend: 'STABLE',
      confidenceScore: 0.85,
      summary: 'Price is anticipated to remain stable over the next 14 days.',
    },
    alternatives: [],
  };

  beforeEach(() => {
    vi.clearAllMocks();
    productService.getProductDetails.mockResolvedValue(mockDetail);
    productService.getProductPriceHistory.mockResolvedValue(mockDetail.priceHistory);
    productService.getProductPriceMeter.mockResolvedValue(mockDetail.priceMeter);
  });

  it('loads and renders product hero, price meter, merchant offers, and price trend', async () => {
    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    // Verify loading completes and title appears
    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 1, name: 'Samsung Galaxy S24 Ultra 256GB' })).toBeInTheDocument();
    });

    // Verify Price Meter section and classifications
    expect(screen.getByText('Statistical Price Meter')).toBeInTheDocument();
    expect(screen.getAllByText(/Excellent Deal/i).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/Current price is at its 90-day lowest/i).length).toBeGreaterThan(0);

    // Verify Merchant Comparison offers
    expect(screen.getByText('Compare Merchant Prices')).toBeInTheDocument();
    expect(screen.getByText('Amazon')).toBeInTheDocument();
    expect(screen.getByText('Flipkart')).toBeInTheDocument();

    // Verify Specifications
    expect(screen.getByText('Product Specifications')).toBeInTheDocument();
    expect(screen.getByText('Galaxy S24 Ultra')).toBeInTheDocument();

    // Verify Price History Chart is mounted
    expect(screen.getByTestId('mock-price-line-chart')).toBeInTheDocument();

    // Verify ML Price Prediction & Insights
    expect(screen.getByText('Price Insights & ML Prediction')).toBeInTheDocument();
    expect(screen.getByText(/Expected Trend: STABLE/i)).toBeInTheDocument();
    expect(screen.getByText(/Confidence: 85%/i)).toBeInTheDocument();
  });

  it('renders "Price tracking has just started for this product." when price points are 0', async () => {
    productService.getProductDetails.mockResolvedValue({
      ...mockDetail,
      priceHistory: { productId: 101, period: '90D', pricePoints: [] },
    });

    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Price tracking has just started for this product.')).toBeInTheDocument();
    });
    expect(screen.queryByTestId('mock-price-line-chart')).not.toBeInTheDocument();
  });

  it('renders "Not enough price history yet." when price points are less than 3', async () => {
    productService.getProductDetails.mockResolvedValue({
      ...mockDetail,
      priceHistory: {
        productId: 101,
        period: '90D',
        pricePoints: [
          { date: '2026-08-01', price: 134999, merchant: 'Amazon' },
          { date: '2026-08-15', price: 129999, merchant: 'Flipkart' },
        ],
      },
    });

    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Not enough price history yet.')).toBeInTheDocument();
    });
    expect(screen.queryByTestId('mock-price-line-chart')).not.toBeInTheDocument();
  });

  it('renders DEMO DATA badge when product is a demo product', async () => {
    productService.getProductDetails.mockResolvedValue({
      ...mockDetail,
      live: false,
      dataSource: 'DEMO',
    });

    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getAllByText('DEMO DATA').length).toBeGreaterThan(0);
    });
  });

  it('handles INSUFFICIENT_DATA price meter correctly with no confident score', async () => {
    productService.getProductDetails.mockResolvedValue({
      ...mockDetail,
      priceMeter: {
        status: 'INSUFFICIENT_DATA',
        hasSufficientData: false,
        score: null,
        classificationLabel: 'Not enough price history yet',
      },
    });

    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Insufficient data')).toBeInTheDocument();
    });
    expect(screen.getAllByText('Not enough price history yet').length).toBeGreaterThan(0);
    expect(screen.getByText('Not enough verified price history yet')).toBeInTheDocument();
    expect(screen.queryByText('Poor buying time')).not.toBeInTheDocument();
    expect(screen.queryByText('Historical Price Stats')).not.toBeInTheDocument();
  });

  it('shows honest empty state, hides Buy on Stores, and rejects unreliable stock image when no verified offers exist', async () => {
    productService.getProductDetails.mockResolvedValue({
      ...mockDetail,
      imageUrl: 'https://images.unsplash.com/photo-1610945265064-0e34e5519bbf?w=600',
      currentLowestPrice: null,
      bestCurrentPrice: null,
      cheapestMerchant: null,
      offers: [],
      merchantOffers: [],
      priceMeter: {
        status: 'INSUFFICIENT_DATA',
        hasSufficientData: false,
        score: null,
        classificationLabel: 'Not enough price history yet',
      },
      priceHistory: { productId: 101, period: '90D', pricePoints: [] },
    });

    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('No verified retailer offers')).toBeInTheDocument();
    });
    expect(screen.queryByText(/Available on/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/Buy on/i)).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Explore retailer websites/i })).toHaveAttribute('href', '#compare-prices');
    expect(screen.queryByText('₹0')).not.toBeInTheDocument();
    expect(screen.getByLabelText('Samsung Galaxy S24 Ultra 256GB placeholder')).toBeInTheDocument();
  });

  it('renders single verified offer with actual retailer Buy button and fallback on image error', async () => {
    productService.getProductDetails.mockResolvedValue({
      ...mockDetail,
      imageUrl: 'https://commons.wikimedia.org/wiki/Special:FilePath/S24Ultra.png',
      offers: [
        {
          id: 1,
          merchant: 'Amazon',
          price: 119999,
          productUrl: 'https://www.amazon.in/dp/B0CS5X828N',
          live: true,
          dataSource: 'VERIFIED_LIVE',
          inStock: true,
        },
      ],
    });

    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Available on Amazon')).toBeInTheDocument();
    });
    expect(screen.getByText('1 Verified Offer')).toBeInTheDocument();
    const buyBtn = screen.getByRole('link', { name: /Buy on Amazon · ₹1,19,999/i });
    expect(buyBtn).toHaveAttribute('href', 'https://www.amazon.in/dp/B0CS5X828N');

    const heroImg = screen.getByRole('img', { name: 'Samsung Galaxy S24 Ultra 256GB' });
    fireEvent.error(heroImg);
    expect(screen.getByLabelText('Samsung Galaxy S24 Ultra 256GB placeholder')).toBeInTheDocument();
  });

  it('renders stale offer with clear Last Known Price and Stale labels', async () => {
    productService.getProductDetails.mockResolvedValue({
      ...mockDetail,
      offers: [
        {
          id: 9,
          merchant: 'Flipkart',
          price: 124999,
          productUrl: 'https://www.flipkart.com/s24/p/itm999',
          live: false,
          dataSource: 'STALE',
          inStock: true,
        },
      ],
    });

    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Last recorded on Flipkart (Stale)')).toBeInTheDocument();
    });
    expect(screen.getByText(/Last Known Price \(Flipkart\)/i)).toBeInTheDocument();
    expect(screen.getByText('Last known price')).toBeInTheDocument();
    expect(screen.queryByText(/Available on Flipkart/i)).not.toBeInTheDocument();
  });

  it('opens Price Alert modal with honest monitoring notice and saves target price', async () => {
    productService.getProductDetails.mockResolvedValue({
      ...mockDetail,
      currentLowestPrice: null,
      bestCurrentPrice: null,
      offers: [],
      merchantOffers: [],
    });

    render(
      <MemoryRouter initialEntries={['/products/101']}>
        <Routes>
          <Route path="/products/:productId" element={<ProductDetailsPage />} />
        </Routes>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Price Alert/i })).toBeInTheDocument();
    });
    fireEvent.click(screen.getByRole('button', { name: /Price Alert/i }));

    expect(screen.getByText(/Live background price monitoring is currently unavailable/i)).toBeInTheDocument();
    expect(screen.getByText('Live price currently unavailable')).toBeInTheDocument();

    const input = screen.getByPlaceholderText('e.g. 64999');
    fireEvent.change(input, { target: { value: '99999' } });
    fireEvent.click(screen.getByRole('button', { name: /Activate Alert/i }));

    await waitFor(() => {
      expect(createPriceAlert).toHaveBeenCalledWith(expect.objectContaining({
        productId: 101,
        targetPrice: 99999,
      }));
    });
    expect(screen.getByText('Target Price Saved!')).toBeInTheDocument();
  });
});
