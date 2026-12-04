import React, { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';

export const SmartphoneComparisonModal = ({
  isOpen,
  onClose,
  comparisonData,
  loading = false,
  error = null,
}) => {
  const [onlyDifferences, setOnlyDifferences] = useState(false);

  useEffect(() => {
    const handleKeyDown = (e) => {
      if (e.key === 'Escape' && isOpen) {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const smartphones = comparisonData?.smartphones || [];
  const rows = comparisonData?.rows || [];
  const visibleRows = onlyDifferences ? rows.filter((r) => r.differs) : rows;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 backdrop-blur-xs p-3 sm:p-6 overflow-y-auto"
      role="dialog"
      aria-modal="true"
      aria-label="Smartphone Side-by-Side Comparison"
    >
      <div className="bg-white rounded-3xl shadow-2xl border border-slate-200 w-full max-w-6xl max-h-[90vh] flex flex-col overflow-hidden">
        {/* Header */}
        <div className="flex flex-wrap items-center justify-between gap-3 px-6 py-4 border-b border-slate-200 bg-slate-50/70">
          <div>
            <h2 className="text-lg sm:text-xl font-black text-slate-900">
              Smartphone Side-by-Side Comparison
            </h2>
            <p className="text-xs text-slate-500 mt-0.5">
              {comparisonData?.summary || 'Comparing selected smartphone models and variants.'}
            </p>
          </div>
          <div className="flex items-center gap-3">
            <label className="flex items-center gap-2 text-xs font-semibold text-slate-700 cursor-pointer">
              <input
                type="checkbox"
                checked={onlyDifferences}
                onChange={(e) => setOnlyDifferences(e.target.checked)}
                className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
              />
              <span>Highlight differences only</span>
            </label>
            <button
              type="button"
              onClick={onClose}
              className="px-3 py-1.5 rounded-xl text-xs font-bold bg-slate-200 hover:bg-slate-300 text-slate-800 transition cursor-pointer"
            >
              Close
            </button>
          </div>
        </div>

        {/* Body */}
        <div className="flex-1 overflow-auto p-4 sm:p-6">
          {loading && (
            <div className="py-12 text-center text-sm font-semibold text-slate-500">
              Loading smartphone comparison...
            </div>
          )}

          {error && !loading && (
            <div className="p-4 rounded-2xl bg-rose-50 border border-rose-200 text-rose-700 text-sm font-medium">
              {error}
            </div>
          )}

          {!loading && !error && smartphones.length > 0 && (
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse min-w-[600px]">
                <thead>
                  <tr className="border-b border-slate-200">
                    <th className="py-3 px-3 text-xs font-bold uppercase tracking-wider text-slate-500 w-44">
                      Specification
                    </th>
                    {smartphones.map((phone) => (
                      <th key={phone.id} className="py-3 px-3 align-top min-w-[180px]">
                        <div className="flex flex-col gap-2">
                          {phone.imageUrl ? (
                            <img
                              src={phone.imageUrl}
                              alt={phone.name}
                              className="h-20 w-auto object-contain self-start"
                            />
                          ) : (
                            <div className="w-14 h-14 rounded-xl bg-indigo-50 flex items-center justify-center text-2xl">
                              📱
                            </div>
                          )}
                          <Link
                            to={`/products/${phone.id}`}
                            className="text-sm font-bold text-slate-900 hover:text-indigo-600 line-clamp-2"
                          >
                            {phone.name}
                          </Link>
                          <div className="text-xs font-semibold text-slate-500">
                            {phone.lowestVerifiedPrice != null
                              ? `₹${Number(phone.lowestVerifiedPrice).toLocaleString('en-IN')}`
                              : 'No verified offers available'}
                          </div>
                        </div>
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {visibleRows.map((row) => (
                    <tr
                      key={row.key}
                      className={row.differs ? 'bg-amber-50/40' : 'hover:bg-slate-50/60'}
                    >
                      <td className="py-2.5 px-3 text-xs font-semibold text-slate-700">
                        <div className="text-[10px] font-bold uppercase tracking-wider text-slate-400">
                          {row.section}
                        </div>
                        <div className="flex items-center gap-1.5">
                          <span>{row.label}</span>
                          {row.differs && (
                            <span className="px-1.5 py-0.5 rounded bg-amber-100 text-amber-800 text-[9px] font-bold uppercase">
                              Diff
                            </span>
                          )}
                        </div>
                      </td>
                      {smartphones.map((phone) => {
                        const val = row.values?.[phone.id] ?? 'Not available';
                        const isMissing = val === 'Not available';
                        return (
                          <td
                            key={`${row.key}-${phone.id}`}
                            className={`py-2.5 px-3 text-xs ${
                              isMissing ? 'text-slate-400 italic' : 'text-slate-900 font-medium'
                            }`}
                          >
                            {val}
                          </td>
                        );
                      })}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
    </div>
  );
};

export default SmartphoneComparisonModal;
