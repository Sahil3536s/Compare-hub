import React from 'react';

export const LaptopFilterPanel = ({
  facets = {},
  filters,
  onChangeFilter,
  onSelectPriceRange,
  onReset,
  activeFilterCount = 0,
}) => {
  const brands = facets?.brands || [];
  const procMfgs = facets?.processorManufacturers || [];
  const ramOptions = facets?.ramOptions || [];
  const storageOptions = facets?.storageOptions || [];
  const storageTypes = facets?.storageTypes || [];
  const gpuTypes = facets?.gpuTypes || [];
  const screenSizes = facets?.screenSizes || [];
  const resolutions = facets?.displayResolutions || [];
  const refreshRates = facets?.refreshRates || [];
  const operatingSystems = facets?.operatingSystems || [];
  const priceRanges = facets?.priceRanges || [];

  const renderChipSection = (title, key, options, selectedValue) => {
    if (!options || options.length === 0) return null;
    return (
      <div className="space-y-2 pt-4 border-t border-slate-100">
        <label className="text-xs font-bold uppercase tracking-wider text-slate-500 block">
          {title}
        </label>
        <div className="flex flex-wrap gap-1.5">
          <button
            type="button"
            onClick={() => onChangeFilter(key, 'all')}
            className={`text-xs font-semibold px-2.5 py-1.5 rounded-xl transition cursor-pointer ${
              !selectedValue || selectedValue === 'all'
                ? 'bg-indigo-600 text-white font-bold shadow-xs'
                : 'bg-slate-100 hover:bg-slate-200 text-slate-700'
            }`}
          >
            All
          </button>
          {options.map((opt) => {
            const val = typeof opt === 'string' ? opt : opt.value;
            const count = typeof opt === 'object' ? opt.count : null;
            const isSelected = String(selectedValue).toLowerCase() === String(val).toLowerCase();
            return (
              <button
                key={val}
                type="button"
                onClick={() => onChangeFilter(key, isSelected ? 'all' : val)}
                className={`text-xs font-semibold px-2.5 py-1.5 rounded-xl transition cursor-pointer ${
                  isSelected
                    ? 'bg-indigo-600 text-white font-bold shadow-xs'
                    : 'bg-slate-100 hover:bg-slate-200 text-slate-700'
                }`}
              >
                {val}{count != null ? ` (${count})` : ''}
              </button>
            );
          })}
        </div>
      </div>
    );
  };

  return (
    <div className="space-y-5">
      <div className="flex items-center justify-between pb-3 border-b border-slate-100">
        <div className="flex items-center gap-2">
          <span className="font-extrabold text-sm text-slate-900">Laptop Filters</span>
          {activeFilterCount > 0 && (
            <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-indigo-100 text-indigo-700">
              {activeFilterCount}
            </span>
          )}
        </div>
        <button
          type="button"
          onClick={onReset}
          className="text-xs font-bold text-indigo-600 hover:text-indigo-800 transition cursor-pointer"
        >
          Clear All
        </button>
      </div>

      {/* Price Ranges */}
      <div className="space-y-2.5">
        <label className="text-xs font-bold uppercase tracking-wider text-slate-500 block">
          Verified Price Range
        </label>
        {priceRanges.some((b) => b.count > 0) && (
          <div className="flex flex-col gap-1">
            {priceRanges
              .filter((b) => b.count > 0)
              .map((bucket) => {
                const isSelected = filters.priceRangeId === bucket.id;
                return (
                  <button
                    key={bucket.id}
                    type="button"
                    onClick={() => onSelectPriceRange(isSelected ? null : bucket)}
                    className={`text-left text-xs font-semibold px-3 py-1.5 rounded-xl transition flex items-center justify-between cursor-pointer ${
                      isSelected
                        ? 'bg-indigo-600 text-white font-bold'
                        : 'bg-slate-50 hover:bg-slate-100 text-slate-700'
                    }`}
                  >
                    <span>{bucket.label}</span>
                    <span className={`text-[11px] ${isSelected ? 'text-indigo-100' : 'text-slate-400'}`}>
                      {bucket.count}
                    </span>
                  </button>
                );
              })}
          </div>
        )}
        <div className="grid grid-cols-2 gap-2 pt-1">
          <div>
            <label className="text-[10px] font-semibold text-slate-400 block mb-1">Min (₹)</label>
            <input
              type="number"
              min="0"
              value={filters.minPrice}
              onChange={(e) => onChangeFilter('minPrice', e.target.value)}
              placeholder="Any"
              className="w-full text-xs font-mono px-2.5 py-1.5 rounded-xl border border-slate-200 bg-slate-50 focus:bg-white focus:outline-hidden focus:border-indigo-500"
            />
          </div>
          <div>
            <label className="text-[10px] font-semibold text-slate-400 block mb-1">Max (₹)</label>
            <input
              type="number"
              min="0"
              value={filters.maxPrice}
              onChange={(e) => onChangeFilter('maxPrice', e.target.value)}
              placeholder="Any"
              className="w-full text-xs font-mono px-2.5 py-1.5 rounded-xl border border-slate-200 bg-slate-50 focus:bg-white focus:outline-hidden focus:border-indigo-500"
            />
          </div>
        </div>
      </div>

      {renderChipSection('Brand', 'brand', brands, filters.brand)}
      {renderChipSection('Processor Brand', 'processorManufacturer', procMfgs, filters.processorManufacturer)}
      {renderChipSection('RAM', 'ramGb', ramOptions, filters.ramGb)}
      {renderChipSection('Storage', 'storageGb', storageOptions, filters.storageGb)}
      {renderChipSection('Storage Type', 'storageType', storageTypes, filters.storageType)}
      {renderChipSection('Graphics', 'gpuType', gpuTypes, filters.gpuType)}
      {renderChipSection('Screen Size', 'minScreenSize', screenSizes.map((s) => ({ value: s.value.replace('"', ''), count: s.count })), filters.minScreenSize)}
      {renderChipSection('Resolution', 'displayResolution', resolutions, filters.displayResolution)}
      {renderChipSection('Refresh Rate', 'minRefreshRate', refreshRates.map((r) => ({ value: r.value.replace('Hz', ''), count: r.count })), filters.minRefreshRate)}
      {renderChipSection('Operating System', 'os', operatingSystems, filters.os)}

      <div className="space-y-2.5 pt-4 border-t border-slate-100">
        <label className="text-xs font-bold uppercase tracking-wider text-slate-500 block">
          Max Weight (kg)
        </label>
        <input
          type="number"
          min="0"
          step="0.1"
          value={filters.maxWeightKg}
          onChange={(e) => onChangeFilter('maxWeightKg', e.target.value)}
          placeholder="e.g. 1.5"
          className="w-full text-xs font-mono px-2.5 py-1.5 rounded-xl border border-slate-200 bg-slate-50 focus:bg-white focus:outline-hidden focus:border-indigo-500"
        />
      </div>

      <div className="space-y-2 pt-4 border-t border-slate-100">
        <label className="flex items-center gap-2.5 cursor-pointer text-xs font-semibold text-slate-700">
          <input
            type="checkbox"
            checked={Boolean(filters.touchscreen)}
            onChange={(e) => onChangeFilter('touchscreen', e.target.checked)}
            className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
          />
          <span>Touchscreen only</span>
        </label>
        <label className="flex items-center gap-2.5 cursor-pointer text-xs font-semibold text-slate-700">
          <input
            type="checkbox"
            checked={Boolean(filters.inStockOnly)}
            onChange={(e) => onChangeFilter('inStockOnly', e.target.checked)}
            className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
          />
          <span>Only show with in-stock offers</span>
        </label>
      </div>
    </div>
  );
};

export default LaptopFilterPanel;
