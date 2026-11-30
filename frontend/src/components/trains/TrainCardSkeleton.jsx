import React from 'react';

/**
 * TrainCardSkeleton
 *
 * Loading skeleton matching the structure and dimensions of TrainCard.
 *
 * @param {Object} props
 * @param {number} [props.count=3] - Number of skeleton cards to render
 * @param {string} [props.className=''] - Additional Tailwind classes
 */
export const TrainCardSkeleton = ({ count = 3, className = '' }) => {
  const items = Array.from({ length: count }, (_, i) => i);

  return (
    <div
      role="status"
      aria-label="Loading train search results"
      data-testid="train-card-skeleton"
      className={`space-y-4 ${className}`}
    >
      {items.map((idx) => (
        <div
          key={idx}
          className="bg-white rounded-3xl border border-slate-200/90 p-5 sm:p-6 shadow-xs animate-pulse flex flex-col justify-between space-y-5"
        >
          {/* Header */}
          <div className="flex items-center justify-between border-b border-slate-100 pb-4">
            <div className="flex items-center gap-3">
              <div className="w-11 h-11 bg-slate-200 rounded-2xl shrink-0" />
              <div className="space-y-2">
                <div className="h-4 bg-slate-200 rounded-md w-36 sm:w-48" />
                <div className="h-3 bg-slate-200 rounded-md w-24 sm:w-32" />
              </div>
            </div>
            <div className="h-7 bg-slate-200 rounded-xl w-24" />
          </div>

          {/* Timeline & Route */}
          <div className="py-2 grid grid-cols-1 sm:grid-cols-3 items-center gap-4 text-center sm:text-left">
            <div className="space-y-2">
              <div className="h-7 bg-slate-200 rounded-lg w-20 mx-auto sm:mx-0" />
              <div className="h-4 bg-slate-200 rounded-md w-28 mx-auto sm:mx-0" />
            </div>

            <div className="flex flex-col items-center space-y-2">
              <div className="h-3 bg-slate-200 rounded-md w-16" />
              <div className="w-28 h-1 bg-slate-200 rounded-full" />
              <div className="h-3 bg-slate-200 rounded-md w-24" />
            </div>

            <div className="space-y-2 sm:text-right flex flex-col sm:items-end">
              <div className="h-7 bg-slate-200 rounded-lg w-20" />
              <div className="h-4 bg-slate-200 rounded-md w-28" />
            </div>
          </div>

          {/* Class Fares Placeholder */}
          <div className="bg-slate-50 rounded-2xl p-3 border border-slate-100 space-y-2">
            <div className="h-3 bg-slate-200 rounded w-28" />
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2">
              {[1, 2, 3, 4].map((c) => (
                <div key={c} className="h-12 bg-slate-200/80 rounded-xl" />
              ))}
            </div>
          </div>

          {/* Footer */}
          <div className="pt-4 border-t border-slate-100 flex items-center justify-between">
            <div className="space-y-1.5">
              <div className="h-3 bg-slate-200 rounded w-16" />
              <div className="h-6 bg-slate-200 rounded-md w-24" />
            </div>
            <div className="h-10 bg-slate-200 rounded-xl w-32" />
          </div>
        </div>
      ))}
    </div>
  );
};

export default TrainCardSkeleton;
