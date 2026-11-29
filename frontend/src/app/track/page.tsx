"use client";

import { useState } from "react";
import { Search } from "lucide-react";
import { MOCK_COMPLAINTS } from "@/lib/mock-data";
import { StatusBadge, LoadingSkeleton, EmptyState, ErrorAlert } from "@/components/state-views";

type ViewState = "loaded" | "loading" | "empty" | "error";

export default function TrackPage() {
  const [query, setQuery] = useState("LKV-2026-RDS-000142");
  const [viewState, setViewState] = useState<ViewState>("loaded");

  const match = MOCK_COMPLAINTS.find(
    (c) => c.referenceId.toLowerCase() === query.trim().toLowerCase()
  );

  function handleSearch(e: React.FormEvent) {
    e.preventDefault();
    setViewState("loading");
    setTimeout(() => {
      if (!query.trim()) {
        setViewState("empty");
      } else if (query.trim().toUpperCase() === "ERROR") {
        setViewState("error");
      } else if (!match) {
        setViewState("empty");
      } else {
        setViewState("loaded");
      }
    }, 300);
  }

  return (
    <div className="max-w-3xl mx-auto space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F4C4C]">Track Your Complaint</h1>
        <p className="text-sm text-[#4B5563] mt-1">
          Enter your reference ID (for example <span className="font-mono-code">LKV-2026-RDS-000142</span> or{" "}
          <span className="font-mono-code">LKV-2026-ELC-000089</span>).
        </p>
      </div>

      {/* Search Form */}
      <form onSubmit={handleSearch} className="flex flex-col sm:flex-row gap-2">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-[#4B5563] absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="LKV-2026-RDS-000142"
            aria-label="Complaint reference ID"
            className="w-full pl-9 pr-3 py-2.5 bg-white border border-[#E5E7EB] rounded text-sm font-mono-code min-h-[44px]"
          />
        </div>
        <button
          type="submit"
          className="px-5 py-2.5 text-sm font-semibold text-white bg-[#B5502B] hover:bg-[#9E4322] rounded min-h-[44px]"
        >
          Search
        </button>
      </form>

      {/* State Preview Bar (for testing UI states in skeleton mode) */}
      <div className="flex flex-wrap items-center gap-2 text-xs text-[#4B5563]">
        <span>Preview UI State:</span>
        {(["loaded", "loading", "empty", "error"] as ViewState[]).map((s) => (
          <button
            key={s}
            type="button"
            onClick={() => setViewState(s)}
            className={`px-2.5 py-1 rounded border ${
              viewState === s
                ? "bg-[#0F4C4C] text-white border-[#0F4C4C]"
                : "bg-white text-[#4B5563] border-[#E5E7EB]"
            }`}
          >
            {s}
          </button>
        ))}
      </div>

      {/* States */}
      {viewState === "loading" && <LoadingSkeleton rows={2} />}

      {viewState === "error" && (
        <ErrorAlert
          message="Could not fetch complaint timeline (mock error preview). Please try again."
          onRetry={() => setViewState("loaded")}
        />
      )}

      {viewState === "empty" && (
        <EmptyState
          title="No complaint found for that ID"
          description="Check the format (LKV-2026-DEPT-######) or file a new grievance."
          actionLabel="File a complaint"
          actionHref="/submit"
        />
      )}

      {viewState === "loaded" && match && (
        <div className="space-y-4">
          <div className="bg-white border border-[#E5E7EB] p-5 rounded space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="font-mono-code text-sm font-semibold text-[#0F4C4C]">
                {match.referenceId}
              </span>
              <StatusBadge status={match.status} />
            </div>
            <h2 className="text-lg font-bold text-[#111827]">{match.title}</h2>
            <p className="text-sm text-[#4B5563]">{match.description}</p>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 pt-3 border-t border-[#E5E7EB] text-xs">
              <div>
                <span className="text-[#4B5563] block">Department</span>
                <span className="font-semibold text-[#111827]">{match.department}</span>
              </div>
              <div>
                <span className="text-[#4B5563] block">Zone &amp; Ward</span>
                <span className="font-semibold text-[#111827]">{match.zone} · {match.ward}</span>
              </div>
              <div>
                <span className="text-[#4B5563] block">SLA Due Date</span>
                <span className="font-mono-code font-semibold text-[#A8481F]">{match.slaDueAt}</span>
              </div>
            </div>
          </div>

          {/* Timeline */}
          <div className="bg-white border border-[#E5E7EB] p-5 rounded">
            <h3 className="text-sm font-bold text-[#111827] mb-4">Progress Timeline</h3>
            <ol className="space-y-4 border-l-2 border-[#E5E7EB] pl-4">
              {match.timeline.map((ev) => (
                <li key={ev.id} className="relative">
                  <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                    <span className="font-semibold text-[#0F4C4C]">{ev.action}</span>
                    <span className="font-mono-code text-[#4B5563]">{ev.timestamp}</span>
                  </div>
                  <p className="text-sm text-[#111827] mt-0.5">{ev.note}</p>
                  <p className="text-xs text-[#4B5563] mt-0.5">By: {ev.actor}</p>
                </li>
              ))}
            </ol>
          </div>
        </div>
      )}
    </div>
  );
}
