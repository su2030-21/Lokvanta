"use client";

import { useState } from "react";
import { Search } from "lucide-react";
import { trackComplaint, ApiClientError } from "@/lib/api";
import type { ComplaintItem } from "@/lib/types";
import { formatIst } from "@/lib/format";
import { StatusBadge, LoadingSkeleton, EmptyState, ErrorAlert } from "@/components/state-views";

type ViewState = "idle" | "loaded" | "loading" | "empty" | "error";

export default function TrackPage() {
  const [query, setQuery] = useState("");
  const [viewState, setViewState] = useState<ViewState>("idle");
  const [complaint, setComplaint] = useState<ComplaintItem | null>(null);
  const [errorMsg, setErrorMsg] = useState("Could not fetch complaint timeline.");

  async function runSearch() {
    if (!query.trim()) {
      setViewState("empty");
      return;
    }
    setViewState("loading");
    try {
      const result = await trackComplaint(query);
      if (!result) {
        setComplaint(null);
        setViewState("empty");
      } else {
        setComplaint(result);
        setViewState("loaded");
      }
    } catch (err) {
      setErrorMsg(err instanceof ApiClientError ? err.message : "Network error while tracking complaint.");
      setViewState("error");
    }
  }

  function handleSearch(e: React.FormEvent) {
    e.preventDefault();
    void runSearch();
  }

  return (
    <div className="max-w-3xl mx-auto space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F4C4C]">Track Your Complaint</h1>
        <p className="text-sm text-[#4B5563] mt-1">
          Enter your reference ID (e.g. <span className="font-mono-code">LKV-2026-RDS-001000</span>) to see its current status.
        </p>
      </div>

      <form onSubmit={handleSearch} className="flex flex-col sm:flex-row gap-2">
        <div className="relative flex-1">
          <Search aria-hidden="true" className="w-4 h-4 text-[#4B5563] absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="LKV-2026-RDS-001000-K7F3QX"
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

      {viewState === "idle" && (
        <EmptyState
          title="Enter a complaint ID above"
          description="Public tracking shows status, assigned department, SLA due date, and timeline without exposing personal details."
        />
      )}

      {viewState === "loading" && <LoadingSkeleton rows={2} />}

      {viewState === "error" && (
        <ErrorAlert message={errorMsg} onRetry={() => void runSearch()} />
      )}

      {viewState === "empty" && (
        <EmptyState
          title="No complaint found for that ID"
          description="Check the format (LKV-2026-DEPT-######-XXXXXX) or file a new grievance."
          actionLabel="File a complaint"
          actionHref="/submit"
        />
      )}

      {viewState === "loaded" && complaint && (
        <div className="space-y-4">
          <div className="bg-white border border-[#E5E7EB] p-5 rounded space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="font-mono-code text-sm font-semibold text-[#0F4C4C]">
                {complaint.referenceId}
              </span>
              <StatusBadge status={complaint.status} />
            </div>
            <h2 className="text-lg font-bold text-[#111827]">{complaint.title}</h2>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 pt-3 border-t border-[#E5E7EB] text-xs">
              <div>
                <span className="text-[#4B5563] block">Department</span>
                <span className="font-semibold text-[#111827]">{complaint.department}</span>
              </div>
              <div>
                <span className="text-[#4B5563] block">Zone &amp; Ward</span>
                <span className="font-semibold text-[#111827]">{complaint.zone} · {complaint.ward}</span>
              </div>
              <div>
                <span className="text-[#4B5563] block">SLA Due Date</span>
                <span className="font-mono-code font-semibold text-[#A8481F]">{formatIst(complaint.slaDueAt)}</span>
              </div>
            </div>
          </div>

          <div className="bg-white border border-[#E5E7EB] p-5 rounded">
            <h3 className="text-sm font-bold text-[#111827] mb-4">Progress Timeline</h3>
            <ol className="space-y-4 border-l-2 border-[#E5E7EB] pl-4">
              {complaint.timeline.map((ev) => (
                <li key={ev.id}>
                  <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                    <span className="font-semibold text-[#0F4C4C]">{ev.action}</span>
                    <span className="font-mono-code text-[#4B5563]">{formatIst(ev.timestamp)}</span>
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
