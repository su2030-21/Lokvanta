"use client";

import { useState } from "react";
import Link from "next/link";
import { MOCK_COMPLAINTS, type Complaint } from "@/lib/mock-data";
import { StatusBadge, LoadingSkeleton, EmptyState, ErrorAlert } from "@/components/state-views";

export default function CitizenPage() {
  const [items, setItems] = useState<Complaint[]>(MOCK_COMPLAINTS);
  const [viewState, setViewState] = useState<"loaded" | "loading" | "empty" | "error">("loaded");
  const [ratingTarget, setRatingTarget] = useState<string | null>(null);
  const [rating, setRating] = useState(5);

  function acceptFix(refId: string) {
    setItems((prev) =>
      prev.map((c) => (c.referenceId === refId ? { ...c, status: "RESOLVED", rating } : c))
    );
    setRatingTarget(null);
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-[#0F4C4C]">My Complaints</h1>
          <p className="text-sm text-[#4B5563]">Citizen dashboard — reply to clarifications and verify fixes.</p>
        </div>
        <Link
          href="/submit"
          className="px-4 py-2.5 text-sm font-semibold text-white bg-[#B5502B] hover:bg-[#9E4322] rounded min-h-[44px] inline-flex items-center self-start"
        >
          File a complaint
        </Link>
      </div>

      {/* State Preview Bar */}
      <div className="flex flex-wrap items-center gap-2 text-xs text-[#4B5563]">
        <span>Preview UI State:</span>
        {(["loaded", "loading", "empty", "error"] as const).map((s) => (
          <button
            key={s}
            type="button"
            onClick={() => setViewState(s)}
            className={`px-2.5 py-1 rounded border ${
              viewState === s ? "bg-[#0F4C4C] text-white border-[#0F4C4C]" : "bg-white border-[#E5E7EB]"
            }`}
          >
            {s}
          </button>
        ))}
      </div>

      {viewState === "loading" && <LoadingSkeleton rows={3} />}
      {viewState === "error" && (
        <ErrorAlert message="Failed to load your complaints (mock error state)." onRetry={() => setViewState("loaded")} />
      )}
      {viewState === "empty" && (
        <EmptyState
          title="You have not filed any complaints yet"
          description="Submit your first civic grievance to track its SLA and named officer."
          actionLabel="File a complaint"
          actionHref="/submit"
        />
      )}

      {viewState === "loaded" && (
        <div className="space-y-3">
          {items.map((c) => (
            <div key={c.referenceId} className="bg-white border border-[#E5E7EB] p-5 rounded space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <Link href="/track" className="font-mono-code text-sm font-semibold text-[#0F4C4C] hover:underline">
                  {c.referenceId}
                </Link>
                <StatusBadge status={c.status} />
              </div>
              <h2 className="font-bold text-[#111827]">{c.title}</h2>
              <p className="text-xs text-[#4B5563]">
                {c.department} · {c.zone} ({c.ward}) · SLA Due: <span className="font-mono-code">{c.slaDueAt}</span>
              </p>
              {c.status === "RESOLUTION_PROPOSED" && (
                <div className="pt-2 border-t border-[#E5E7EB] flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => setRatingTarget(c.referenceId)}
                    className="px-4 py-2 text-xs font-semibold text-white bg-[#0F4C4C] rounded min-h-[40px]"
                  >
                    Accept &amp; Rate Fix
                  </button>
                  <button
                    type="button"
                    onClick={() =>
                      setItems((prev) =>
                        prev.map((x) => (x.referenceId === c.referenceId ? { ...x, status: "REOPENED" } : x))
                      )
                    }
                    className="px-4 py-2 text-xs font-semibold text-[#A8481F] border border-[#E5E7EB] rounded min-h-[40px]"
                  >
                    Not Fixed (Reopen)
                  </button>
                </div>
              )}
              {c.rating && (
                <p className="text-xs font-semibold text-emerald-800">Verified &amp; Rated: {c.rating} / 5</p>
              )}
            </div>
          ))}
        </div>
      )}

      {/* Rating Modal */}
      {ratingTarget && (
        <div className="fixed inset-0 bg-black/40 flex items-center justify-center p-4 z-50">
          <div className="bg-white border border-[#E5E7EB] p-6 rounded max-w-sm w-full space-y-4">
            <h3 className="font-bold text-lg text-[#0F4C4C]">Verify Resolution</h3>
            <p className="text-sm text-[#4B5563]">Rate the resolution for {ratingTarget} (1–5):</p>
            <select
              value={rating}
              onChange={(e) => setRating(Number(e.target.value))}
              className="w-full px-3 py-2 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
            >
              {[5, 4, 3, 2, 1].map((n) => (
                <option key={n} value={n}>{n} / 5</option>
              ))}
            </select>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setRatingTarget(null)}
                className="px-4 py-2 text-sm border border-[#E5E7EB] rounded min-h-[44px]"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => acceptFix(ratingTarget)}
                className="px-4 py-2 text-sm font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px]"
              >
                Confirm Closure
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
