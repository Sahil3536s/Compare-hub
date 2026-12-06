import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import CompareLandingPage from '../pages/CompareLandingPage';
import SmartphoneCard from '../components/smartphones/SmartphoneCard';

describe('CompareLandingPage & SmartphoneCard Price Visibility', () => {
  it('renders separate Smartphones and Laptops category cards with required copy and buttons', () => {
    render(
      <MemoryRouter initialEntries={['/compare']}>
        <Routes>
          <Route path="/compare" element={<CompareLandingPage />} />
          <Route path="/smartphones" element={<div>Smartphones Interface</div>} />
          <Route path="/laptops" element={<div>Laptops Interface</div>} />
        </Routes>
      </MemoryRouter>
    );

    expect(screen.getByText('Smartphones')).toBeInTheDocument();
    expect(
      screen.getByText(
        'Compare smartphone specifications, cameras, processors, batteries, RAM, storage and prices.'
      )
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Compare Smartphones/i })).toBeInTheDocument();

    expect(screen.getByText('Laptops')).toBeInTheDocument();
    expect(
      screen.getByText(
        'Compare laptop processors, GPUs, RAM, storage, displays, batteries and prices.'
      )
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Compare Laptops/i })).toBeInTheDocument();
  });

  it('navigates to Smartphones interface when Compare Smartphones is clicked', () => {
    render(
      <MemoryRouter initialEntries={['/compare']}>
        <Routes>
          <Route path="/compare" element={<CompareLandingPage />} />
          <Route path="/smartphones" element={<div>Smartphones Interface</div>} />
          <Route path="/laptops" element={<div>Laptops Interface</div>} />
        </Routes>
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: /Compare Smartphones/i }));
    expect(screen.getByText('Smartphones Interface')).toBeInTheDocument();
  });

  it('navigates to Laptops interface when Compare Laptops is clicked', () => {
    render(
      <MemoryRouter initialEntries={['/compare']}>
        <Routes>
          <Route path="/compare" element={<CompareLandingPage />} />
          <Route path="/smartphones" element={<div>Smartphones Interface</div>} />
          <Route path="/laptops" element={<div>Laptops Interface</div>} />
        </Routes>
      </MemoryRouter>
    );

    fireEvent.click(screen.getByRole('button', { name: /Compare Laptops/i }));
    expect(screen.getByText('Laptops Interface')).toBeInTheDocument();
  });

  it('displays genuine verified current offer with merchant, count, timestamp, and retailer link', () => {
    render(
      <MemoryRouter>
        <SmartphoneCard
          smartphone={{
            id: 1,
            name: 'Apple iPhone 15 Pro',
            brand: 'Apple',
            lowestVerifiedPrice: 127990,
            cheapestMerchant: 'Amazon',
            cheapestProductUrl: 'https://www.amazon.in/dp/B0CHX1W1XY',
            priceFreshnessStatus: 'VERIFIED_LIVE',
            lastVerifiedAt: '2026-11-30T10:00:00Z',
            verifiedOfferCount: 2,
            catalogueOnly: false,
            specs: { ram: '8GB', storage: '128GB' },
          }}
        />
      </MemoryRouter>
    );

    expect(screen.getByText(/Lowest Verified Price · Amazon/i)).toBeInTheDocument();
    expect(screen.getByText(/1,27,990/)).toBeInTheDocument();
    expect(screen.getByText('2 verified offers')).toBeInTheDocument();
    const link = screen.getByRole('link', { name: /Visit Amazon/i });
    expect(link).toHaveAttribute('href', 'https://www.amazon.in/dp/B0CHX1W1XY');
  });

  it('displays stale offer with Last known price label instead of live price label', () => {
    render(
      <MemoryRouter>
        <SmartphoneCard
          smartphone={{
            id: 2,
            name: 'Samsung Galaxy S24 Ultra',
            brand: 'Samsung',
            lowestVerifiedPrice: 119999,
            cheapestMerchant: 'Flipkart',
            cheapestProductUrl: 'https://www.flipkart.com/s24-ultra/p/itm123',
            priceFreshnessStatus: 'STALE',
            lastVerifiedAt: '2026-11-25T10:00:00Z',
            verifiedOfferCount: 1,
            catalogueOnly: false,
            specs: { ram: '12GB', storage: '256GB' },
          }}
        />
      </MemoryRouter>
    );

    expect(screen.getByText(/Last known price · Flipkart/i)).toBeInTheDocument();
    expect(screen.queryByText(/Lowest Verified Price/i)).not.toBeInTheDocument();
    expect(screen.getByText(/1,19,999/)).toBeInTheDocument();
  });

  it('displays Live price currently unavailable and never ₹0 when no verified offers exist', () => {
    render(
      <MemoryRouter>
        <SmartphoneCard
          smartphone={{
            id: 3,
            name: 'Google Pixel 9',
            brand: 'Google',
            lowestVerifiedPrice: null,
            verifiedOfferCount: 0,
            catalogueOnly: true,
            specs: { ram: '12GB', storage: '128GB' },
          }}
        />
      </MemoryRouter>
    );

    expect(screen.getByText('Live price currently unavailable')).toBeInTheDocument();
    expect(screen.queryByText('₹0')).not.toBeInTheDocument();
  });

  it('shows a sensible placeholder when product image is missing or fails to load', () => {
    render(
      <MemoryRouter>
        <SmartphoneCard
          smartphone={{
            id: 4,
            name: 'Nothing Phone 2a',
            brand: 'Nothing',
            imageUrl: 'https://example.invalid/broken-phone.png',
            lowestVerifiedPrice: null,
            verifiedOfferCount: 0,
            catalogueOnly: true,
          }}
        />
      </MemoryRouter>
    );

    const img = screen.getByRole('img', { name: 'Nothing Phone 2a' });
    fireEvent.error(img);
    expect(screen.getByLabelText('Nothing Phone 2a placeholder')).toBeInTheDocument();
  });
});
