import React, { useState, useEffect } from 'react';
import { useNavigate } from 'react-router-dom';
import { isReliableProductImageUrl } from '../../utils/imageUtils';

export const SmartphoneCard = ({
  smartphone,
  isSelectedForCompare = false,
  onToggleCompare,
  compareDisabled = false,
}) => {
  const navigate = useNavigate();
  const [imgFailed, setImgFailed] = useState(false);

  const imageUrl = smartphone?.imageUrl;
  useEffect(() => {
    setImgFailed(false);
  }, [imageUrl]);

  if (!smartphone) return null;

  const {
    id,
    name = 'Unnamed Smartphone',
    brand,
    specs = {},
    lowestVerifiedPrice,
    cheapestMerchant,
    cheapestProductUrl,
    priceFreshnessStatus,
    lastVerifiedAt,
    verifiedOfferCount = 0,
    offers = [],
    catalogueOnly = true,
  } = smartphone;

  const handleOpenDetails = () => {
    if (id) {
      navigate(`/products/${id}`);
    }
  };

  const handleCompareClick = (e) => {
    e.stopPropagation();
    if (onToggleCompare) {
      onToggleCompare(smartphone);
    }
  };

  const hasVerifiedPrice = lowestVerifiedPrice !== null && lowestVerifiedPrice !== undefined && Number(lowestVerifiedPrice) > 0;
  const isStalePrice = hasVerifiedPrice && priceFreshnessStatus === 'STALE';
  const retailerUrl = cheapestProductUrl || offers?.[0]?.productUrl || null;
  const verifiedTimestamp = lastVerifiedAt || offers?.[0]?.lastUpdated || null;
  const formattedVerifiedDate = verifiedTimestamp
    ? new Date(verifiedTimestamp).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })
    : null;
  const specPills = [
    specs?.ram,
    specs?.storage,
    specs?.networkType,
    specs?.displaySizeInches ? `${specs.displaySizeInches}"` : null,
    specs?.refreshRateHz ? `${specs.refreshRateHz}Hz` : null,
  ].filter(Boolean);

  return (
    <div
      onClick={handleOpenDetails}
      role="button"
      tabIndex={0}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          handleOpenDetails();
        }
      }}
      className={`bg-white rounded-2xl border overflow-hidden shadow-xs hover:shadow-lg transition-all duration-200 flex flex-col cursor-pointer group focus:outline-hidden focus:ring-2 focus:ring-indigo-500 ${
        isSelectedForCompare ? 'border-indigo-500 ring-2 ring-indigo-500/20' : 'border-slate-200 hover:border-indigo-200'
      }`}
    >
      {/* Image Area */}
      <div className="relative bg-gradient-to-b from-slate-50 to-slate-100/60 p-5 flex items-center justify-center min-h-[190px] overflow-hidden">
        {isReliableProductImageUrl(imageUrl) && !imgFailed ? (
          <img
            src={imageUrl}
            alt={name}
            className="max-h-40 w-auto object-contain group-hover:scale-105 transition-transform duration-300"
            loading="lazy"
            onError={() => setImgFailed(true)}
          />
        ) : (
          <div
            className="w-20 h-20 rounded-2xl bg-indigo-50 flex items-center justify-center text-3xl text-indigo-400"
            aria-label={`${name} placeholder`}
          >
            📱
          </div>
        )}

        {/* Top-left badges */}
        <div className="absolute top-3 left-3 flex flex-col gap-1.5 z-10">
          {verifiedOfferCount > 0 && (
            <span className="bg-indigo-600 text-white text-[11px] font-bold px-2.5 py-0.5 rounded-full shadow-xs">
              {verifiedOfferCount} {verifiedOfferCount === 1 ? 'Offer' : 'Offers'}
            </span>
          )}
          {catalogueOnly && (
            <span className="bg-slate-800/85 text-white text-[10px] font-semibold px-2 py-0.5 rounded-full">
              Catalogue Spec
            </span>
          )}
        </div>

        {/* Compare Toggle Button */}
        <button
          type="button"
          onClick={handleCompareClick}
          disabled={!isSelectedForCompare && compareDisabled}
          aria-label={isSelectedForCompare ? `Remove ${name} from comparison` : `Compare ${name}`}
          className={`absolute top-3 right-3 px-2.5 py-1.5 rounded-xl text-[11px] font-bold transition shadow-xs z-10 cursor-pointer ${
            isSelectedForCompare
              ? 'bg-indigo-600 text-white border border-indigo-600'
              : compareDisabled
                ? 'bg-slate-100 text-slate-400 border border-slate-200 cursor-not-allowed'
                : 'bg-white/90 text-slate-700 hover:bg-indigo-50 hover:text-indigo-700 border border-slate-200'
          }`}
        >
          {isSelectedForCompare ? '✓ Compared' : '+ Compare'}
        </button>
      </div>

      {/* Card Body */}
      <div className="p-5 flex-1 flex flex-col justify-between space-y-4">
        <div className="space-y-2">
          <div className="flex items-center gap-1.5 flex-wrap text-xs">
            {brand && (
              <span className="font-bold text-slate-700 bg-slate-100 px-2 py-0.5 rounded-md">
                {brand}
              </span>
            )}
            {specs?.variant && (
              <span className="font-semibold text-violet-700 bg-violet-50 px-2 py-0.5 rounded-md">
                {specs.variant}
              </span>
            )}
            {specs?.launchYear && (
              <span className="text-slate-500 bg-slate-50 border border-slate-200 px-2 py-0.5 rounded-md">
                {specs.launchYear}
              </span>
            )}
          </div>

          <h3 className="font-bold text-base text-slate-900 group-hover:text-indigo-600 transition-colors line-clamp-2 leading-snug">
            {name}
          </h3>

          {specs?.model && specs.model.toLowerCase() !== name.toLowerCase() && (
            <p className="text-xs text-slate-500 truncate">
              Model: {specs.model}{specs.modelNumber ? ` (${specs.modelNumber})` : ''}
            </p>
          )}

          {/* Spec Pills */}
          {specPills.length > 0 && (
            <div className="flex flex-wrap gap-1.5 pt-1">
              {specPills.map((pill) => (
                <span
                  key={pill}
                  className="text-[11px] font-semibold bg-slate-100 text-slate-700 px-2 py-0.5 rounded"
                >
                  {pill}
                </span>
              ))}
            </div>
          )}

          {specs?.processor && (
            <p className="text-xs text-slate-600 truncate pt-0.5">
              <span className="font-semibold text-slate-500">CPU:</span> {specs.processor}
            </p>
          )}
        </div>

        {/* Pricing / Offers Footer */}
        <div className="pt-3 border-t border-slate-100 flex items-end justify-between gap-2">
          <div className="min-w-0">
            {hasVerifiedPrice ? (
              <>
                <div className={`text-[11px] font-semibold ${isStalePrice ? 'text-amber-700' : 'text-slate-500'}`}>
                  {isStalePrice ? 'Last known price' : 'Lowest Verified Price'}
                  {cheapestMerchant ? ` · ${cheapestMerchant}` : ''}
                </div>
                <div className="text-lg font-black text-slate-900 font-mono">
                  ₹{Number(lowestVerifiedPrice).toLocaleString('en-IN')}
                </div>
                <div className="flex flex-wrap items-center gap-x-2 gap-y-0.5 text-[10px] text-slate-500 mt-0.5">
                  {verifiedOfferCount > 0 && (
                    <span>{verifiedOfferCount} {verifiedOfferCount === 1 ? 'verified offer' : 'verified offers'}</span>
                  )}
                  {formattedVerifiedDate && (
                    <span>· {isStalePrice ? 'Last updated' : 'Verified'} {formattedVerifiedDate}</span>
                  )}
                  {retailerUrl && (
                    <a
                      href={retailerUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      onClick={(e) => e.stopPropagation()}
                      className="text-indigo-600 font-semibold hover:underline"
                    >
                      Visit {cheapestMerchant || 'Retailer'} ↗
                    </a>
                  )}
                </div>
              </>
            ) : (
              <div className="text-xs font-semibold text-slate-500 py-1">
                Live price currently unavailable
              </div>
            )}
          </div>

          <span className="text-xs font-bold text-indigo-600 group-hover:underline shrink-0">
            Details →
          </span>
        </div>
      </div>
    </div>
  );
};

export default SmartphoneCard;
