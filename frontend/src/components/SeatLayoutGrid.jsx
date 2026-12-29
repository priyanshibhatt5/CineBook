/**
 * Visual physical seat-layout renderer supporting REGULAR, PREMIUM, RECLINER,
 * BLOCKED, MAINTENANCE, and empty aisle grid positions.
 * On customer views (onSeatClick omitted), strictly informational — never implies booking availability.
 */
function seatClasses(seat, selectedSeatId) {
  const base =
    'flex h-8 w-9 items-center justify-center rounded-md border text-[10px] font-semibold transition select-none';
  const selectedRing = selectedSeatId === seat.id ? ' ring-2 ring-white ring-offset-1 ring-offset-cinema-surface' : '';

  if (seat.status === 'BLOCKED') {
    return `${base} border-red-500/60 bg-red-500/20 text-red-300${selectedRing}`;
  }
  if (seat.status === 'MAINTENANCE') {
    return `${base} border-amber-500/60 bg-amber-500/20 text-amber-200${selectedRing}`;
  }
  if (seat.category === 'RECLINER') {
    return `${base} border-purple-400/70 bg-purple-500/25 text-purple-200${selectedRing}`;
  }
  if (seat.category === 'PREMIUM') {
    return `${base} border-sky-400/70 bg-sky-500/25 text-sky-200${selectedRing}`;
  }
  return `${base} border-emerald-400/60 bg-emerald-500/20 text-emerald-200${selectedRing}`;
}

export function SeatLayoutGrid({ layout, selectedSeatId, onSeatClick, onEmptyCellClick }) {
  if (!layout) return null;

  const byPos = new Map();
  const rowLabels = new Map();
  for (const seat of layout.seats || []) {
    byPos.set(`${seat.gridRow}:${seat.gridCol}`, seat);
    if (!rowLabels.has(seat.gridRow)) {
      rowLabels.set(seat.gridRow, seat.rowLabel);
    }
  }

  const rows = Array.from({ length: layout.totalRows }, (_, r) => r);
  const cols = Array.from({ length: layout.totalCols }, (_, c) => c);

  return (
    <div className="rounded-2xl border border-cinema-border bg-cinema-bg/70 p-5">
      <div className="mx-auto mb-6 max-w-md rounded-full border-t-4 border-cinema-accent/80 bg-gradient-to-b from-cinema-accent/15 to-transparent py-1.5 text-center text-[11px] font-semibold uppercase tracking-widest text-slate-300">
        Screen
      </div>

      <div className="overflow-x-auto pb-2">
        <div className="mx-auto inline-flex min-w-full flex-col items-center gap-2">
          {rows.map((r) => (
            <div key={r} className="flex items-center gap-1.5">
              <span className="w-6 text-right text-[11px] font-semibold text-slate-400">
                {rowLabels.get(r) || String.fromCharCode(65 + (r % 26))}
              </span>
              {cols.map((c) => {
                const seat = byPos.get(`${r}:${c}`);
                if (!seat) {
                  return onEmptyCellClick ? (
                    <button
                      key={c}
                      type="button"
                      title={`Empty / aisle (${r}, ${c}) — click to add seat`}
                      onClick={() => onEmptyCellClick(r, c)}
                      className="flex h-8 w-9 items-center justify-center rounded-md border border-dashed border-cinema-border/60 text-[10px] text-slate-600 hover:border-slate-400 hover:text-slate-300"
                    >
                      +
                    </button>
                  ) : (
                    <div
                      key={c}
                      aria-label={`Aisle ${r}-${c}`}
                      className="h-8 w-9 rounded-md border border-dashed border-cinema-border/30"
                    />
                  );
                }

                const label = `${seat.displayLabel} (${seat.category}, ${seat.status})`;
                return onSeatClick ? (
                  <button
                    key={c}
                    type="button"
                    title={label}
                    aria-label={label}
                    onClick={() => onSeatClick(seat)}
                    className={`${seatClasses(seat, selectedSeatId)} cursor-pointer hover:brightness-125`}
                  >
                    {seat.displayLabel}
                  </button>
                ) : (
                  <div
                    key={c}
                    title={label}
                    aria-label={label}
                    className={seatClasses(seat, null)}
                  >
                    {seat.displayLabel}
                  </div>
                );
              })}
            </div>
          ))}
        </div>
      </div>

      <div className="mt-6 flex flex-wrap items-center justify-center gap-4 border-t border-cinema-border pt-4 text-[11px] text-slate-300">
        <LegendItem swatch="border-emerald-400/60 bg-emerald-500/20" label="Regular" />
        <LegendItem swatch="border-sky-400/70 bg-sky-500/25" label="Premium" />
        <LegendItem swatch="border-purple-400/70 bg-purple-500/25" label="Recliner" />
        <LegendItem swatch="border-red-500/60 bg-red-500/20" label="Blocked" />
        <LegendItem swatch="border-amber-500/60 bg-amber-500/20" label="Maintenance" />
        <LegendItem swatch="border-dashed border-cinema-border/60 bg-transparent" label="Aisle / Empty" />
      </div>
    </div>
  );
}

function LegendItem({ swatch, label }) {
  return (
    <span className="flex items-center gap-1.5">
      <span className={`inline-block h-3.5 w-4 rounded border ${swatch}`} />
      {label}
    </span>
  );
}
