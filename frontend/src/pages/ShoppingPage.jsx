import React, { useState, useEffect, useCallback } from 'react';
import { useSearchParams } from 'react-router-dom';
import { searchProducts } from '../services/productService';
import SearchBar from '../components/SearchBar';
import ProductCard from '../components/shopping/ProductCard';
import CanonicalProductCard from '../components/shopping/CanonicalProductCard';
import ProductFilterPanel from '../components/shopping/ProductFilterPanel';
import PriceHistoryModal from '../components/PriceHistoryModal';
import ProductComparisonModal from '../components/ProductComparisonModal';
import PriceAlertModal from '../components/PriceAlertModal';
import AuthModal from '../components/AuthModal';
import { useAuth } from '../context/AuthContext';
import AiRecommendationCard from '../components/AiRecommendationCard';
import RankingExplanationBanner from '../components/RankingExplanationBanner';
import LoadingSkeleton from '../components/LoadingSkeleton';
import ResultHeader from '../components/shopping/ResultHeader';
import ErrorState from '../components/ErrorState';
import EmptyState from '../components/EmptyState';
import PersonalizedRankingToolbar from '../components/PersonalizedRankingToolbar';
import { saveProduct } from '../services/savedService';
import { recordSearchHistory } from '../services/historyService';
import SmartphonesPage from './SmartphonesPage';
import LaptopsPage from './LaptopsPage';


export const ShoppingPage = () => {
  const [searchParams, setSearchParams] = useSearchParams();
  const initialQuery = searchParams.get('q') || '';
  const urlCat = (searchParams.get('category') || '').toLowerCase();
  const activeCompareTab = urlCat === 'smartphones' ? 'smartphones' : (urlCat === 'laptops' ? 'laptops' : 'all');
  const handleCompareTabChange = (tab) => {
    if (tab === activeCompareTab) return;
    const next = new URLSearchParams();
    if (tab !== 'all') { next.set('category', tab); }
    setSearchParams(next);
  };

  const [query, setQuery] = useState(initialQuery);
  const [selectedCategory, setSelectedCategory] = useState('All Categories');
  const [selectedMerchant, setSelectedMerchant] = useState('all'); // 'all' | 'Amazon' | 'Flipkart' | 'Croma'
  const [selectedBrand, setSelectedBrand] = useState('all');
  const [minPrice, setMinPrice] = useState('');
  const [maxPrice, setMaxPrice] = useState(200000);
  const [selectedRating, setSelectedRating] = useState('');
  const [inStockOnly, setInStockOnly] = useState(false);
  const [selectedRam, setSelectedRam] = useState('all');
  const [selectedStorage, setSelectedStorage] = useState('all');
  const [selectedDelivery, setSelectedDelivery] = useState('all');

  // Universal Dynamic Facets & Filters
  const [availableBrands, setAvailableBrands] = useState([]);
  const [availableCategories, setAvailableCategories] = useState([]);
  const [availableMerchants, setAvailableMerchants] = useState([]);
  const [dynamicFilters, setDynamicFilters] = useState({});
  const [selectedDynamicFilters, setSelectedDynamicFilters] = useState({});

  // Pagination State
  const [page, setPage] = useState(1);
  const [pageSize] = useState(20);
  const [totalPages, setTotalPages] = useState(1);
  const [hasMore, setHasMore] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);

  // 4 Ranking Tabs: 'best' (Best Value) | 'price_asc' (Cheapest) | 'rating' (Highest Rated) | 'fastest_delivery' (Fastest Delivery)
  const [sortBy, setSortBy] = useState('best');

  const [rankingWeights, setRankingWeights] = useState({
    price: 40,
    rating: 20,
    discount: 15,
    delivery: 15,
    reliability: 10,
  });
  const [rankingPreset, setRankingPreset] = useState('BALANCED');

  const [mobileFiltersOpen, setMobileFiltersOpen] = useState(false);

  const [offers, setOffers] = useState([]);
  const [canonicalProducts, setCanonicalProducts] = useState([]);
  const [viewMode, setViewMode] = useState('canonical'); // 'canonical' | 'all_offers'
  const [totalOffers, setTotalOffers] = useState(0);
  const [cheapestPrice, setCheapestPrice] = useState(null);
  const [cheapestMerchant, setCheapestMerchant] = useState(null);
  const [aiRecommendation, setAiRecommendation] = useState(null);
  const [rankingSummary, setRankingSummary] = useState(null);
  const [failedProviders, setFailedProviders] = useState([]);
  const [marketplaceSearchLinks, setMarketplaceSearchLinks] = useState({});
  const [successfulProviders, setSuccessfulProviders] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  const { isAuthenticated } = useAuth();
  const [authModalOpen, setAuthModalOpen] = useState(false);

  const [comparedOfferKeys, setComparedOfferKeys] = useState([]);

  // Price History Modal state
  const [historyModalOpen, setHistoryModalOpen] = useState(false);
  const [selectedProductForHistory, setSelectedProductForHistory] = useState(null);

  // Side-by-Side Product Comparison Modal state
  const [comparisonModalOpen, setComparisonModalOpen] = useState(false);
  const [selectedOfferForComparison, setSelectedOfferForComparison] = useState(null);

  // Price Alert Modal state
  const [priceAlertModalOpen, setPriceAlertModalOpen] = useState(false);
  const [selectedOfferForAlert, setSelectedOfferForAlert] = useState(null);

  const handleOpenPriceHistory = (offer) => {
    setSelectedProductForHistory(offer);
    setHistoryModalOpen(true);
  };

  const handleOpenComparison = (offer) => {
    setSelectedOfferForComparison(offer);
    setComparisonModalOpen(true);
    if (offer && offer.productName) {
      recordSearchHistory(
        offer.productName,
        'PRODUCT_COMPARE',
        `${offer.merchant || 'Multi-Store'} Comparison`,
        `/shopping?q=${encodeURIComponent(offer.productName)}`
      );
    }
  };

  const handleSaveOffer = async (offer) => {
    if (!isAuthenticated) {
      setAuthModalOpen(true);
      return;
    }
    try {
      await saveProduct({
        productId: offer.productId,
        savedPrice: offer.effectivePrice || offer.price,
        savedMerchant: offer.merchant,
      });
    } catch (err) {
      console.error('Failed to save product:', err);
    }
  };

  const handleOpenPriceAlert = (offer) => {
    if (!isAuthenticated) {
      setAuthModalOpen(true);
      return;
    }
    setSelectedOfferForAlert(offer);
    setPriceAlertModalOpen(true);
  };

  const handleCompareToggle = (offer) => {
    const key = `${offer.merchant}-${offer.productName}`;
    setComparedOfferKeys((prev) =>
      prev.includes(key) ? prev.filter((k) => k !== key) : [...prev, key]
    );
    handleOpenComparison(offer);
  };

  const handleDynamicFilterChange = (facetName, value) => {
    setSelectedDynamicFilters((prev) => {
      const next = { ...prev };
      if (!value || value.toLowerCase() === 'all') {
        delete next[facetName];
      } else {
        next[facetName] = value;
      }
      return next;
    });
  };

  const dynamicFilterCount = Object.keys(selectedDynamicFilters).length;

  const activeFilterCount =
    (selectedBrand !== 'all' ? 1 : 0) +
    (selectedRating ? 1 : 0) +
    (inStockOnly ? 1 : 0) +
    (selectedRam !== 'all' ? 1 : 0) +
    (selectedStorage !== 'all' ? 1 : 0) +
    (selectedDelivery !== 'all' ? 1 : 0) +
    (selectedMerchant !== 'all' ? 1 : 0) +
    (selectedCategory !== 'All Categories' ? 1 : 0) +
    (minPrice !== '' && minPrice > 0 || maxPrice < 200000 ? 1 : 0) +
    dynamicFilterCount;

  const fetchOffers = useCallback(async (pageNum = 1, append = false) => {
    if (append) {
      setLoadingMore(true);
    } else {
      setLoading(true);
      setError(null);
    }
    try {
      const data = await searchProducts({
        query: query.trim(),
        category: selectedCategory,
        merchant: selectedMerchant,
        brand: selectedBrand,
        minPrice: minPrice !== '' && minPrice > 0 ? minPrice : '',
        maxPrice: maxPrice,
        inStock: inStockOnly ? true : '',
        sortBy: sortBy,
        minRating: selectedRating,
        ram: selectedRam,
        storage: selectedStorage,
        delivery: selectedDelivery,
        page: pageNum,
        pageSize: pageSize,
        attributeFilters: selectedDynamicFilters,
      });

      if (append) {
        setOffers((prev) => [...prev, ...(data.offers || [])]);
        if (data.canonicalProducts && data.canonicalProducts.length > 0) {
          setCanonicalProducts((prev) => [...prev, ...data.canonicalProducts]);
        }
        setPage(pageNum);
      } else {
        setOffers(data.offers || []);
        setCanonicalProducts(data.canonicalProducts || []);
        setPage(1);
        setAvailableBrands(data.availableBrands || []);
        setAvailableCategories(data.availableCategories || []);
        setAvailableMerchants(data.availableMerchants || []);
        setDynamicFilters(data.dynamicFilters || {});
        setSuccessfulProviders(data.successfulProviders || []);
        setMarketplaceSearchLinks(data.marketplaceSearchLinks || {});
      }

      setTotalOffers(data.totalOffers != null ? data.totalOffers : (data.offers ? data.offers.length : 0));
      setQuery(data.query || query);
      setHasMore(Boolean(data.hasMore));
      setTotalPages(data.totalPages || 1);
      setCheapestPrice(data.cheapestPrice);
      setCheapestMerchant(data.cheapestMerchant);
      setAiRecommendation(data.aiRecommendation || null);
      setRankingSummary(data.rankingSummary || null);
      setFailedProviders(data.failedProviders || []);
    } catch (err) {
      console.error('Failed to load shopping offers:', err);
      setError(err.message || 'Unable to connect to shopping comparison engine');
    } finally {
      if (append) {
        setLoadingMore(false);
      } else {
        setLoading(false);
      }
    }
  }, [
    query,
    selectedCategory,
    selectedMerchant,
    selectedBrand,
    minPrice,
    maxPrice,
    inStockOnly,
    sortBy,
    selectedRating,
    selectedRam,
    selectedStorage,
    selectedDelivery,
    pageSize,
    selectedDynamicFilters,
  ]);

  useEffect(() => {
    fetchOffers(1, false);
  }, [fetchOffers]);

  useEffect(() => {
    const urlQ = searchParams.get('q') || '';
    if (urlQ !== query) {
      setQuery(urlQ);
    }
  }, [searchParams]);

  const handleLoadMore = () => {
    if (!loading && !loadingMore && hasMore) {
      fetchOffers(page + 1, true);
    }
  };

  const handleSearch = (newQuery) => {
    setQuery(newQuery);
    if (newQuery) {
      setSearchParams({ q: newQuery });
      recordSearchHistory(newQuery, 'SHOPPING', 'Product Search', `/shopping?q=${encodeURIComponent(newQuery)}`);
    } else {
      setSearchParams({});
    }
  };

  const handlePreferenceChange = ({ preset, weights }) => {
    setRankingPreset(preset);
    setRankingWeights(weights);

    // Re‑score offers dynamically on frontend for instant feedback
    if (offers && offers.length > 0) {
      const wPrice = (weights.price || 40) / 100;
      const wRating = (weights.rating || 20) / 100;
      const wDiscount = (weights.discount || 15) / 100;
      const wDelivery = (weights.delivery || 15) / 100;
      const wTrust = (weights.reliability || 10) / 100;

      const validPrices = offers
        .map((o) => Number(o?.effectivePrice || o?.price || 0))
        .filter((p) => !isNaN(p) && p > 0);
      const minP = validPrices.length > 0 ? Math.min(...validPrices) : 0;
      const maxP = validPrices.length > 0 ? Math.max(...validPrices) : 1;
      const pRange = maxP - minP;

      const scored = offers.map((offer) => {
        const p = Number(offer?.effectivePrice || offer?.price || 0);
        const normP = pRange > 0 ? Math.max(0, Math.min(1, (maxP - p) / pRange)) : 1.0;
        const normR = (offer.rating || 3.0) / 5.0;
        const normD = (offer.discountPercent || 0) / 100;
        const normDel = offer.delivery?.toLowerCase().includes('same day') || offer.delivery?.toLowerCase().includes('today')
          ? 1.0
          : offer.delivery?.toLowerCase().includes('tomorrow')
          ? 0.85
          : 0.6;
        const normT = offer.inStock ? 0.8 : 0.4;
        const totalScore = Math.round((normP * wPrice + normR * wRating + normD * wDiscount + normDel * wDelivery + normT * wTrust) * 100);
        return { ...offer, rankingScore: totalScore };
      });

      if (sortBy === 'best') {
        scored.sort((a, b) => (b.rankingScore || 0) - (a.rankingScore || 0));
        if (scored.length > 0) {
          scored[0].isBestValue = true;
          for (let i = 1; i < scored.length; i++) { scored[i].isBestValue = false; }
        }
      }

      setOffers(scored);
    }
  };

  const resetFilters = () => {
    setSelectedCategory('All Categories');
    setSelectedMerchant('all');
    setSelectedBrand('all');
    setMinPrice('');
    setMaxPrice(200000);
    setSelectedRating('');
    setInStockOnly(false);
    setSelectedRam('all');
    setSelectedStorage('all');
    setSelectedDelivery('all');
    setSelectedDynamicFilters({});
    setSortBy('best');
  };

  const rankingTabs = [
    { id: 'price_asc', label: 'Cheapest', icon: '🏷️' },
    { id: 'best', label: 'Best Value', icon: '🏆' },
    { id: 'rating', label: 'Highest Rated', icon: '⭐' },
    { id: 'fastest_delivery', label: 'Fastest Delivery', icon: '⚡' },
  ];

  return (
    <div className="space-y-6 sm:space-y-8 pb-16 min-w-0">
      {/* Compare Category Tabs */}
      <div className="bg-white rounded-2xl border border-slate-200 p-2 shadow-2xs flex flex-wrap items-center gap-2" role="tablist" aria-label="Compare Categories">
        {[
          { id: 'all', label: 'All Products', icon: '🛍️' },
          { id: 'smartphones', label: 'Smartphones', icon: '📱' },
          { id: 'laptops', label: 'Laptops', icon: '💻' },
        ].map((tab) => {
          const isActive = activeCompareTab === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              role="tab"
              aria-selected={isActive}
              onClick={() => handleCompareTabChange(tab.id)}
              className={`px-4 py-2.5 rounded-xl text-xs sm:text-sm font-bold transition flex items-center gap-2 cursor-pointer ${
                isActive
                  ? 'bg-indigo-600 text-white shadow-xs'
                  : 'text-slate-600 hover:bg-slate-100 hover:text-slate-900'
              }`}
            >
              <span>{tab.icon}</span>
              <span>{tab.label}</span>
            </button>
          );
        })}
      </div>

      {activeCompareTab === 'smartphones' && <SmartphonesPage />}
      {activeCompareTab === 'laptops' && <LaptopsPage />}
      {activeCompareTab === 'all' && (
      <>
      {/* Search Header Banner */}
      <div className="bg-gradient-to-r from-indigo-900 via-indigo-800 to-slate-900 rounded-3xl p-6 sm:p-10 text-white shadow-xl">
        <div className="max-w-3xl space-y-4">
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-semibold bg-indigo-500/30 text-indigo-200 border border-indigo-400/30">
            <span>🛍️</span>
            <span>Universal Product Comparison</span>
          </div>
          <h1 className="text-2xl sm:text-4xl lg:text-5xl font-black tracking-tight leading-tight">
            Compare Live Prices Across <span className="text-indigo-400">Trusted Stores</span>
          </h1>
          <p className="text-xs sm:text-base text-indigo-100/80 font-normal leading-relaxed">
            Uncover real-time price disparities across Amazon, Flipkart, Croma and more.
          </p>
          <div className="pt-2">
            <SearchBar
              initialQuery={query}
              onSearch={handleSearch}
              placeholder="Search 'iPhone 15', 'Sony WH-1000XM5' or 'MacBook Air'..."
            />
            <ResultHeader
              query={query}
              totalOffers={totalOffers}
              successfulProviders={successfulProviders}
              failedProviders={failedProviders}
            />
          </div>
        </div>
      </div>

      {/* Personalized Priority Toolbar */}
      <PersonalizedRankingToolbar
        onPreferenceChange={handlePreferenceChange}
        currentPreset={rankingPreset}
        currentWeights={rankingWeights}
      />

      {/* AI Recommendation Banner */}
      {aiRecommendation && (
        <AiRecommendationCard recommendation={aiRecommendation} />
      )}

      {/* Partial Provider Outage Notice */}
      {failedProviders && failedProviders.length > 0 && (
        <div className="bg-amber-50 border border-amber-200/90 rounded-2xl p-4 flex items-start gap-3 shadow-xs">
          <span className="text-xl shrink-0">⚠️</span>
          <div className="text-xs sm:text-sm text-amber-900">
            <div className="font-bold">Some stores couldn't be reached. Showing available results.</div>
            <div className="text-amber-800/90 text-xs mt-0.5">
              Unable to reach {failedProviders.join(', ')} in time. Displaying live verified offers from active stores without interruption.
            </div>
          </div>
        </div>
      )}

      {/* Mobile Filter Trigger Bar */}
      <div className="lg:hidden flex items-center justify-between bg-white p-3.5 rounded-2xl border border-slate-200 shadow-xs">
        <button
          type="button"
          onClick={() => setMobileFiltersOpen(true)}
          className="flex items-center gap-2 text-xs font-bold text-slate-800 bg-slate-100 hover:bg-slate-200 px-4 py-2 rounded-xl transition cursor-pointer min-h-[44px]"
          aria-expanded={mobileFiltersOpen}
          aria-label="Open filters drawer"
        >
          <svg className="w-4 h-4 text-indigo-600" fill="none" stroke="currentColor" viewBox="0 0 24 24">
            <path strokeLinecap="round" strokeLinejoin="round" strokeWidth="2" d="M3 4a1 1 0 011-1h16a1 1 0 011 1v2.586a1 1 0 01-.293.707l-6.414 6.414a1 1 0 00-.293.707V17l-4 4v-6.586a1 1 0 00-.293-.707L3.293 7.293A1 1 0 013 6.586V4z" />
          </svg>
          <span>Filters</span>
          {activeFilterCount > 0 && (
            <span className="w-5 h-5 rounded-full bg-indigo-600 text-white text-[10px] font-bold flex items-center justify-center">
              {activeFilterCount}
            </span>
          )}
        </button>
        <span className="text-xs font-semibold text-slate-500 font-mono">
          {offers.length} offers found
        </span>
      </div>

      {/* Mobile Filter Drawer */}
      {mobileFiltersOpen && (
        <div className="fixed inset-0 z-50 lg:hidden overflow-hidden" role="dialog" aria-modal="true">
          {/* Backdrop */}
          <div
            className="fixed inset-0 bg-slate-900/60 backdrop-blur-xs transition-opacity"
            onClick={() => setMobileFiltersOpen(false)}
          />
          {/* Drawer Sheet */}
          <div className="fixed inset-y-0 right-0 max-w-full flex pl-8">
            <div className="w-screen max-w-md bg-white shadow-2xl flex flex-col justify-between">
              {/* Drawer Header */}
              <div className="p-4 sm:p-5 border-b border-slate-100 flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span className="text-lg">🎛️</span>
                  <h2 className="font-extrabold text-base text-slate-900">Filters</h2>
                  {activeFilterCount > 0 && (
                    <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-indigo-100 text-indigo-700">
                      {activeFilterCount} active
                    </span>
                  )}
                </div>
                <button
                  type="button"
                  onClick={() => setMobileFiltersOpen(false)}
                  className="p-2 rounded-xl text-slate-400 hover:text-slate-600 hover:bg-slate-100 cursor-pointer min-h-[44px] min-w-[44px] flex items-center justify-center"
                  aria-label="Close filters"
                >
                  ✕
                </button>
              </div>

              {/* Scrollable Filters Body */}
              <div className="p-5 overflow-y-auto space-y-6 flex-1">
                <ProductFilterPanel
                  selectedCategory={selectedCategory}
                  setSelectedCategory={setSelectedCategory}
                  selectedMerchant={selectedMerchant}
                  setSelectedMerchant={setSelectedMerchant}
                  selectedBrand={selectedBrand}
                  setSelectedBrand={setSelectedBrand}
                  minPrice={minPrice}
                  setMinPrice={setMinPrice}
                  maxPrice={maxPrice}
                  setMaxPrice={setMaxPrice}
                  selectedRating={selectedRating}
                  setSelectedRating={setSelectedRating}
                  inStockOnly={inStockOnly}
                  setInStockOnly={setInStockOnly}
                  selectedRam={selectedRam}
                  setSelectedRam={setSelectedRam}
                  selectedStorage={selectedStorage}
                  setSelectedStorage={setSelectedStorage}
                  selectedDelivery={selectedDelivery}
                  setSelectedDelivery={setSelectedDelivery}
                  availableBrands={availableBrands}
                  availableCategories={availableCategories}
                  availableMerchants={availableMerchants}
                  dynamicFilters={dynamicFilters}
                  selectedDynamicFilters={selectedDynamicFilters}
                  setSelectedDynamicFilter={handleDynamicFilterChange}
                  onReset={resetFilters}
                  activeFilterCount={activeFilterCount}
                />
              </div>

              {/* Drawer Footer */}
              <div className="p-4 border-t border-slate-100 bg-slate-50 flex items-center gap-3">
                <button
                  type="button"
                  onClick={resetFilters}
                  className="flex-1 py-3 px-4 rounded-xl text-xs font-bold bg-white text-slate-700 border border-slate-200 hover:bg-slate-100 transition cursor-pointer min-h-[44px]"
                >
                  Clear Filters
                </button>
                <button
                  type="button"
                  onClick={() => { setMobileFiltersOpen(false); fetchOffers(); }}
                  className="flex-1 py-3 px-4 rounded-xl text-xs font-bold bg-indigo-600 text-white hover:bg-indigo-700 shadow-xs transition cursor-pointer min-h-[44px]"
                >
                  Apply Filters
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Main Grid Layout */}
      <div className="grid grid-cols-1 lg:grid-cols-4 gap-6 sm:gap-8 items-start">
        {/* LEFT: Desktop Sticky Filter Sidebar */}
        <aside className="hidden lg:block bg-white p-5 sm:p-6 rounded-3xl border border-slate-200 shadow-xs lg:sticky lg:top-24">
          <ProductFilterPanel
            selectedCategory={selectedCategory}
            setSelectedCategory={setSelectedCategory}
            selectedMerchant={selectedMerchant}
            setSelectedMerchant={setSelectedMerchant}
            selectedBrand={selectedBrand}
            setSelectedBrand={setSelectedBrand}
            minPrice={minPrice}
            setMinPrice={setMinPrice}
            maxPrice={maxPrice}
            setMaxPrice={setMaxPrice}
            selectedRating={selectedRating}
            setSelectedRating={setSelectedRating}
            inStockOnly={inStockOnly}
            setInStockOnly={setInStockOnly}
            selectedRam={selectedRam}
            setSelectedRam={setSelectedRam}
            selectedStorage={selectedStorage}
            setSelectedStorage={setSelectedStorage}
            selectedDelivery={selectedDelivery}
            setSelectedDelivery={setSelectedDelivery}
            availableBrands={availableBrands}
            availableCategories={availableCategories}
            availableMerchants={availableMerchants}
            dynamicFilters={dynamicFilters}
            selectedDynamicFilters={selectedDynamicFilters}
            setSelectedDynamicFilter={handleDynamicFilterChange}
            onReset={resetFilters}
            activeFilterCount={activeFilterCount}
          />
        </aside>

        {/* RIGHT: Product Results Feed */}
        <main className="lg:col-span-3 space-y-6 min-w-0">
          {/* Result Header */}
          <ResultHeader
            query={query}
            totalOffers={totalOffers}
            successfulProviders={successfulProviders}
            failedProviders={failedProviders}
          />

          {/* Ranking Tabs */}
          <div className="pt-3 border-t border-slate-100">
            <div className="flex items-center gap-2 overflow-x-auto pb-1 no-scrollbar" role="tablist" aria-label="Ranking tabs">
              {rankingTabs.map((tab) => {
                const isActive = sortBy === tab.id;
                return (
                  <button
                    key={tab.id}
                    role="tab"
                    aria-selected={isActive}
                    onClick={() => setSortBy(tab.id)}
                    className={`px-3.5 py-2 rounded-xl text-xs sm:text-sm font-bold flex items-center gap-1.5 transition cursor-pointer whitespace-nowrap border shrink-0 ${
                      isActive
                        ? 'bg-indigo-600 text-white border-indigo-600 shadow-sm ring-2 ring-indigo-500/20'
                        : 'bg-slate-50 text-slate-700 border-slate-200 hover:bg-slate-100 hover:text-slate-900'
                    }`}
                  >
                    <span>{tab.icon}</span>
                    <span>{tab.label}</span>
                  </button>
                );
              })}
            </div>
          </div>

          {/* View Mode Toggle: Canonical Products vs All Store Offers */}
          {!loading && !error && canonicalProducts.length > 0 && (
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-slate-50 border border-slate-200/80 p-2.5 rounded-2xl">
              <div className="flex items-center gap-1.5 bg-white p-1 rounded-xl shadow-2xs border border-slate-200 text-xs font-bold">
                <button
                  type="button"
                  onClick={() => setViewMode('canonical')}
                  className={`px-3 py-1.5 rounded-lg transition cursor-pointer ${
                    viewMode === 'canonical'
                      ? 'bg-indigo-600 text-white shadow-xs'
                      : 'text-slate-600 hover:text-slate-900'
                  }`}
                >
                  📦 Unified Models ({canonicalProducts.length})
                </button>
                <button
                  type="button"
                  onClick={() => setViewMode('all_offers')}
                  className={`px-3 py-1.5 rounded-lg transition cursor-pointer ${
                    viewMode === 'all_offers'
                      ? 'bg-indigo-600 text-white shadow-xs'
                      : 'text-slate-600 hover:text-slate-900'
                  }`}
                >
                  🏪 All Store Offers ({offers.length})
                </button>
              </div>
              <span className="text-xs text-slate-500 font-medium px-2">
                {viewMode === 'canonical'
                  ? 'Showing canonical models with store price comparison'
                  : 'Showing individual store listings across all merchants'}
              </span>
            </div>
          )}

          {/* Product Feed */}
          {loading ? (
              <LoadingSkeleton type="product-card" count={6} />
          ) : error ? (
              <ErrorState
                  title="Shopping Engine Error"
                  message={error}
                  onRetry={fetchOffers}
              />
          ) : (viewMode === 'canonical' && canonicalProducts.length > 0 ? canonicalProducts.length : offers.length) === 0 ? (
              <>
                <EmptyState
                    title={query ? `No products found for '${query}'` : 'No Products Found'}
                    description="We couldn't find matching products from the currently connected providers."
                    actionText="Search Again"
                    onAction={resetFilters}
                />
                {query.trim() && Object.keys(marketplaceSearchLinks).length > 0 && (
                    <section className="mt-4 rounded-2xl border border-indigo-100 bg-indigo-50/70 p-5" aria-label="Search marketplaces directly">
                      <h3 className="text-sm font-bold text-slate-900">Search this product on marketplaces</h3>
                      <p className="mt-1 text-xs text-slate-600">No verified offers are available in CompareHub right now. Open a store to check its current listings and prices.</p>
                      <div className="mt-3 flex flex-wrap gap-3">
                        {Object.entries(marketplaceSearchLinks).map(([store, url]) => (
                            <a key={store} href={url} target="_blank" rel="noopener noreferrer" className="rounded-xl bg-white px-4 py-2.5 text-sm font-semibold text-indigo-700 border border-indigo-200 hover:bg-indigo-100">
                              Search {store} ↗
                            </a>
                        ))}
                      </div>
                    </section>
                )}
              </>
          ) : viewMode === 'canonical' && canonicalProducts.length > 0 ? (
            <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-5 sm:gap-6">
              {canonicalProducts.map((product, idx) => (
                <CanonicalProductCard
                  key={product.canonicalKey || product.productId || idx}
                  product={product}
                />
              ))}
            </div>
          ) : (
            <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-5 sm:gap-6">
              {offers.map((offer, idx) => {
                const cardKey = `${offer.merchant}-${offer.productName}-${idx}`;
                return (
                  <ProductCard
                    key={cardKey}
                    offer={offer}
                  />
                );
              })}
            </div>
          )}

          {/* Pagination Load More */}
          {!loading && offers.length > 0 && hasMore && (
            <div className="pt-4 pb-6 text-center">
              <button
                type="button"
                onClick={handleLoadMore}
                disabled={loadingMore}
                className="px-8 py-3 rounded-2xl bg-indigo-600 hover:bg-indigo-700 text-white font-bold text-sm shadow-md hover:shadow-lg transition cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed inline-flex items-center gap-2"
              >
                {loadingMore ? (
                  <>
                    <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin" />
                    <span>Loading more offers...</span>
                  </>
                ) : (
                  <>
                    <span>Load More Offers</span>
                    <span className="text-indigo-200 text-xs font-mono font-normal">
                      (Page {page} of {totalPages} • {offers.length} of {totalOffers})
                    </span>
                  </>
                )}
              </button>
            </div>
          )}
        </main>
      </div>

      {/* Modals */}
      <PriceHistoryModal isOpen={historyModalOpen} onClose={() => setHistoryModalOpen(false)} product={selectedProductForHistory} />
      <ProductComparisonModal isOpen={comparisonModalOpen} onClose={() => setComparisonModalOpen(false)} selectedOffer={selectedOfferForComparison} allOffers={offers} onSetPriceAlert={handleOpenPriceAlert} />
      <PriceAlertModal isOpen={priceAlertModalOpen} onClose={() => setPriceAlertModalOpen(false)} product={selectedOfferForAlert} onOpenAuthModal={() => setAuthModalOpen(true)} />
      <AuthModal isOpen={authModalOpen} onClose={() => setAuthModalOpen(false)} />
      </>)}
    </div>
  );
};

export default ShoppingPage;
