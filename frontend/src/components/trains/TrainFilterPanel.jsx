import React from 'react';

/**
 * Supported sorting options matching backend TrainSearchServiceImpl.
 */
export const SORT_OPTIONS = [
  { id: 'cheapest', label: 'Cheapest Fare', icon: '🏷️', description: 'Lowest base fare' },
  { id: 'fastest', label: 'Fastest Duration', icon: '⚡', description: 'Shortest travel time' },
  { id: 'departure', label: 'Departure Time', icon: '🕒', description: 'Earliest departure' },
  { id: 'price_desc', label: 'Price: High to Low', icon: '💎', description: 'Highest fare first' },
];

/**
 * Supported train types matching backend TrainType enum.
 */
export const TRAIN_TYPES = [
  { id: 'all', label: 'All Train Types' },
  { id: 'VANDE_BHARAT', label: 'Vande Bharat Express' },
  { id: 'RAJDHANI', label: 'Rajdhani Express' },
  { id: 'SHATABDI', label: 'Shatabdi Express' },
  { id: 'TEJAS', label: 'Tejas Express' },
  { id: 'DURONTO', label: 'Duronto Express' },
  { id: 'SUPERFAST', label: 'Superfast Express' },
  { id: 'EXPRESS', label: 'Express' },
  { id: 'SPECIAL', label: 'Special Express' },
];

/**
 * Format minutes into a user-friendly hours and minutes string.
 */
export const formatDuration = (mins) => {
  if (!mins || mins >= 2880) return 'Any Duration';
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return `Up to ${h}h${m > 0 ? ` ${m}m` : ''}`;
};

/**
 * TrainFilterPanel
 *
 * Filter and sorting panel for Smart Train search results.
 * Controlled component that communicates state changes upwards through onChange.
 *
 * @param {Object} props
 * @param {string} [props.sortBy='cheapest'] - Current sort criteria
 * @param {string} [props.trainType='all'] - Current train category filter
 * @param {number|null} [props.maxPrice=null] - Maximum price limit in ₹
 * @param {number|null} [props.maxDurationMinutes=null] - Maximum travel time in minutes
 * @param {Function} props.onChange - Callback: ({ sortBy, trainType, maxPrice, maxDurationMinutes }) => void
 * @param {Function} [props.onResetFilters] - Reset callback
 * @param {boolean} [props.isMobileDrawer=false] - When rendered inside a mobile drawer
 * @param {Function} [props.onCloseDrawer] - Close mobile drawer callback
 * @param {string} [props.className=''] - Additional Tailwind classes
 */
export const TrainFilterPanel = ({
  sortBy = 'cheapest',
  trainType = 'all',
  maxPrice = null,
  maxDurationMinutes = null,
  onChange,
  onResetFilters,
  isMobileDrawer = false,
  onCloseDrawer,
  className = '',
}) => {
  // Compute active non-default filters count
  const activeFiltersCount = [
    sortBy !== 'cheapest',
    trainType !== 'all' && trainType !== '',
    maxPrice !== null && maxPrice !== '' && maxPrice < 10000,
    maxDurationMinutes !== null && maxDurationMinutes !== '' && maxDurationMinutes < 2880,
  ].filter(Boolean).length;

  const handleSortChange = (newSort) => {
    if (onChange) {
      onChange({
        sortBy: newSort,
        trainType,
        maxPrice,
        maxDurationMinutes,
      });
    }
  };

  const handleTrainTypeChange = (newType) => {
    if (onChange) {
      onChange({
        sortBy,
        trainType: newType,
        maxPrice,
        maxDurationMinutes,
      });
    }
  };

  const handlePriceChange = (newPrice) => {
    const val = newPrice === '' ? null : Number(newPrice);
    if (onChange) {
      onChange({
        sortBy,
        trainType,
        maxPrice: val,
        maxDurationMinutes,
      });
    }
  };

  const handleDurationChange = (newDuration) => {
    const val = newDuration === '' ? null : Number(newDuration);
    if (onChange) {
      onChange({
        sortBy,
        trainType,
        maxPrice,
        maxDurationMinutes: val,
      });
    }
  };

  const handleReset = () => {
    if (onResetFilters) {
      onResetFilters();
    } else if (onChange) {
      onChange({
        sortBy: 'cheapest',
        trainType: 'all',
        maxPrice: null,
        maxDurationMinutes: null,
      });
    }
  };

  return (
    <div
      data-testid="train-filter-panel"
      role="region"
      aria-label="Train search filters"
      className={`bg-white rounded-3xl border border-slate-200/90 shadow-sm flex flex-col ${
        isMobileDrawer ? 'p-6 h-full overflow-y-auto' : 'p-6'
      } ${className}`}
    >
      {/* Header */}
      <div className="flex items-center justify-between border-b border-slate-100 pb-4 mb-5">
        <div className="flex items-center gap-2">
          <span className="text-base" aria-hidden="true">🎛️</span>
          <h3 className="font-extrabold text-slate-900 text-sm">Sort & Filter</h3>
          {activeFiltersCount > 0 && (
            <span className="px-2 py-0.5 rounded-full bg-indigo-100 text-indigo-700 text-xs font-bold">
              {activeFiltersCount} applied
            </span>
          )}
        </div>

        <div className="flex items-center gap-2">
          {activeFiltersCount > 0 && (
            <button
              type="button"
              onClick={handleReset}
              className="text-xs font-bold text-indigo-600 hover:text-indigo-800 transition cursor-pointer"
            >
              Reset All
            </button>
          )}

          {isMobileDrawer && onCloseDrawer && (
            <button
              type="button"
              onClick={onCloseDrawer}
              aria-label="Close filters"
              className="p-1 rounded-lg text-slate-400 hover:text-slate-600 cursor-pointer"
            >
              ✕
            </button>
          )}
        </div>
      </div>

      <div className="space-y-6">
        {/* 1. Sorting Options */}
        <div>
          <label className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-2.5 block select-none">
            Sort Trains By
          </label>
          <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-1 gap-2">
            {SORT_OPTIONS.map((opt) => {
              const isSelected = sortBy === opt.id;
              return (
                <button
                  key={opt.id}
                  type="button"
                  onClick={() => handleSortChange(opt.id)}
                  className={`w-full text-left p-2.5 rounded-xl border text-xs font-semibold flex items-center justify-between transition cursor-pointer select-none ${
                    isSelected
                      ? 'bg-indigo-50/80 border-indigo-300 text-indigo-900 shadow-2xs'
                      : 'bg-slate-50/70 border-slate-200/80 hover:bg-slate-100 text-slate-700'
                  }`}
                >
                  <div className="flex items-center gap-2">
                    <span aria-hidden="true">{opt.icon}</span>
                    <span>{opt.label}</span>
                  </div>
                  {isSelected && (
                    <span className="w-2 h-2 rounded-full bg-indigo-600" />
                  )}
                </button>
              );
            })}
          </div>
        </div>

        {/* 2. Train Type Filter */}
        <div className="pt-4 border-t border-slate-100">
          <label htmlFor="filter-train-type" className="text-xs font-bold uppercase tracking-wider text-slate-500 mb-2 block select-none">
            Train Category
          </label>
          <select
            id="filter-train-type"
            value={trainType}
            onChange={(e) => handleTrainTypeChange(e.target.value)}
            className="w-full px-3 py-2 bg-slate-50 border border-slate-200 rounded-xl text-xs font-semibold text-slate-800 focus:outline-hidden focus:border-indigo-500 transition cursor-pointer"
          >
            {TRAIN_TYPES.map((type) => (
              <option key={type.id} value={type.id}>
                {type.label}
              </option>
            ))}
          </select>
        </div>

        {/* 3. Maximum Fare Filter */}
        <div className="pt-4 border-t border-slate-100">
          <div className="flex items-center justify-between mb-2 select-none">
            <label htmlFor="filter-max-price" className="text-xs font-bold uppercase tracking-wider text-slate-500">
              Max Benchmark Fare
            </label>
            {maxPrice !== null && (
              <button
                type="button"
                onClick={() => handlePriceChange('')}
                className="text-[10px] text-indigo-600 font-bold hover:underline cursor-pointer"
              >
                Clear
              </button>
            )}
          </div>

          <div className="flex items-center justify-between text-xs font-extrabold text-slate-900 mb-1.5">
            <span>₹500</span>
            <span className="text-indigo-600 bg-indigo-50 px-2 py-0.5 rounded-md border border-indigo-100">
              {maxPrice ? `₹${Number(maxPrice).toLocaleString('en-IN')}` : 'Any Fare'}
            </span>
            <span>₹10,000</span>
          </div>

          <input
            id="filter-max-price"
            type="range"
            min="500"
            max="10000"
            step="100"
            value={maxPrice || 10000}
            onChange={(e) => {
              const val = Number(e.target.value);
              handlePriceChange(val >= 10000 ? '' : val);
            }}
            className="w-full accent-indigo-600 cursor-pointer"
          />
          <p className="text-[10px] text-slate-400 mt-1">
            Illustrative benchmark fares for price comparison.
          </p>
        </div>

        {/* 4. Maximum Duration Filter */}
        <div className="pt-4 border-t border-slate-100">
          <div className="flex items-center justify-between mb-2 select-none">
            <label htmlFor="filter-max-duration" className="text-xs font-bold uppercase tracking-wider text-slate-500">
              Max Journey Duration
            </label>
            {maxDurationMinutes !== null && (
              <button
                type="button"
                onClick={() => handleDurationChange('')}
                className="text-[10px] text-indigo-600 font-bold hover:underline cursor-pointer"
              >
                Clear
              </button>
            )}
          </div>

          <div className="flex items-center justify-between text-xs font-extrabold text-slate-900 mb-1.5">
            <span>3h</span>
            <span className="text-indigo-600 bg-indigo-50 px-2 py-0.5 rounded-md border border-indigo-100">
              {formatDuration(maxDurationMinutes)}
            </span>
            <span>48h</span>
          </div>

          <input
            id="filter-max-duration"
            type="range"
            min="180"
            max="2880"
            step="30"
            value={maxDurationMinutes || 2880}
            onChange={(e) => {
              const val = Number(e.target.value);
              handleDurationChange(val >= 2880 ? '' : val);
            }}
            className="w-full accent-indigo-600 cursor-pointer"
          />
        </div>
      </div>
    </div>
  );
};

export default TrainFilterPanel;
