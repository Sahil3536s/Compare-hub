import React from 'react';
import { useNavigate } from 'react-router-dom';
import { ROUTES } from '../utils/constants';

const CATEGORIES = [
  {
    id: 'smartphones',
    title: 'Smartphones',
    description:
      'Compare smartphone specifications, cameras, processors, batteries, RAM, storage and prices.',
    icon: '📱',
    buttonLabel: 'Compare Smartphones',
    path: ROUTES.SMARTPHONES,
    accent: 'from-indigo-500/10 to-violet-500/10 border-indigo-200',
    iconBg: 'bg-indigo-100 text-indigo-700',
    buttonClass: 'bg-indigo-600 hover:bg-indigo-700 text-white',
    highlights: ['Cameras & Sensors', 'SoC & Performance', 'Battery & Charging', 'RAM & Storage'],
  },
  {
    id: 'laptops',
    title: 'Laptops',
    description:
      'Compare laptop processors, GPUs, RAM, storage, displays, batteries and prices.',
    icon: '💻',
    buttonLabel: 'Compare Laptops',
    path: ROUTES.LAPTOPS,
    accent: 'from-sky-500/10 to-cyan-500/10 border-sky-200',
    iconBg: 'bg-sky-100 text-sky-700',
    buttonClass: 'bg-slate-900 hover:bg-slate-800 text-white',
    highlights: ['CPU & GPU', 'Display & Refresh', 'Memory & NVMe', 'Battery & Weight'],
  },
];

export const CompareLandingPage = () => {
  const navigate = useNavigate();

  return (
    <div className="space-y-8 pb-16 min-w-0">
      {/* Header Banner */}
      <div className="bg-gradient-to-r from-indigo-950 via-indigo-900 to-slate-900 rounded-3xl p-6 sm:p-10 text-white shadow-xl">
        <div className="max-w-3xl space-y-3">
          <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full text-xs font-semibold bg-indigo-500/30 text-indigo-200 border border-indigo-400/30">
            <span>⚖️</span>
            <span>Dedicated Category Comparison</span>
          </div>
          <h1 className="text-2xl sm:text-4xl font-black tracking-tight leading-tight">
            Choose a Category to Compare
          </h1>
          <p className="text-sm sm:text-base text-indigo-100/85 leading-relaxed">
            Compare structured hardware specifications and verified retailer offers side by side — with smartphones and laptops cleanly separated.
          </p>
        </div>
      </div>

      {/* Two Separate Category Cards */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-6 sm:gap-8">
        {CATEGORIES.map((cat) => (
          <div
            key={cat.id}
            data-testid={`compare-category-card-${cat.id}`}
            onClick={() => navigate(cat.path)}
            className={`bg-white rounded-3xl border p-6 sm:p-8 shadow-xs hover:shadow-xl transition-all duration-200 flex flex-col justify-between cursor-pointer group ${cat.accent}`}
          >
            <div className="space-y-5">
              <div className="flex items-center justify-between gap-4">
                <div
                  className={`w-16 h-16 rounded-2xl flex items-center justify-center text-4xl shadow-2xs ${cat.iconBg}`}
                  aria-hidden="true"
                >
                  {cat.icon}
                </div>
                <span className="text-xs font-bold uppercase tracking-wider text-slate-400">
                  Category
                </span>
              </div>

              <div className="space-y-2">
                <h2 className="text-2xl font-black text-slate-900 group-hover:text-indigo-600 transition-colors">
                  {cat.title}
                </h2>
                <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
                  {cat.description}
                </p>
              </div>

              <div className="flex flex-wrap gap-2 pt-1">
                {cat.highlights.map((item) => (
                  <span
                    key={item}
                    className="text-xs font-semibold bg-slate-100 text-slate-700 px-2.5 py-1 rounded-lg"
                  >
                    {item}
                  </span>
                ))}
              </div>
            </div>

            <div className="pt-6 mt-6 border-t border-slate-100">
              <button
                type="button"
                onClick={(e) => {
                  e.stopPropagation();
                  navigate(cat.path);
                }}
                className={`w-full sm:w-auto px-6 py-3 rounded-xl text-sm font-bold transition shadow-xs cursor-pointer ${cat.buttonClass}`}
              >
                {cat.buttonLabel} →
              </button>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};

export default CompareLandingPage;
