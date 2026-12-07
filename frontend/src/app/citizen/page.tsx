"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { getMyComplaints, acceptResolution, reopenComplaint, ApiClientError } from "@/lib/api";
import type { ComplaintItem } from "@/lib/types";
import { formatIst } from "@/lib/format";
import { useLiveUpdates } from "@/lib/use-live-updates";
import { StatusBadge, LoadingSkeleton, EmptyState, ErrorAlert } from "@/components/state-views";
import { Toast, useToast } from "@/components/toast";

type Dialog = { kind: "accept" | "reopen"; refId: string } | null;

function loadMessage(err: unknown): string {
  if (err instanceof ApiClientError && (err.status === 401 || err.status === 403)) {
    return "Please sign in on /login to view your complaints.";
  }
  return err instanceof ApiClientError ? err.message : "Failed to load complaints.";
}

export default function CitizenPage() {
  const [items, setItems] = useState<ComplaintItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [rating, setRating] = useState(5);
  const [reason, setReason] = useState("");
  const [pending, setPending] = useState(false);
  const { message: toastMessage, show: showToast } = useToast();

  // Loads data; a failed background refresh keeps the old list and only shows a toast.
  const load = useCallback((silent: boolean) =>
    getMyComplaints()
      .then((data) => { setItems(data); setError(null); })
      .catch((err) => {
        if (silent) showToast("Could not refresh your complaints. Showing the last loaded data.");
        else setError(loadMessage(err));
      })
      .finally(() => setLoading(false)),
  [showToast]);

  useEffect(() => {
    void load(false);
  }, [load]);

  useLiveUpdates(() => void load(true));

  function retry() {
    setLoading(true);
    setError(null);
    void load(false);
  }

  function open(kind: "accept" | "reopen", refId: string) {
    setRating(5);
    setReason("");
    setDialog({ kind, refId });
  }

  async function confirm() {
    if (!dialog || pending) return;
    if (dialog.kind === "reopen" && reason.trim().length < 5) {
      showToast("Please say briefly what is still wrong (at least 5 characters).");
      return;
    }
    setPending(true);
    try {
      if (dialog.kind === "accept") await acceptResolution(dialog.refId, { rating });
      else await reopenComplaint(dialog.refId, reason.trim());
      setDialog(null);
      await load(true);
    } catch (err) {
      showToast(err instanceof ApiClientError ? err.message : "That did not work. Please try again.");
    } finally {
      setPending(false);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-[#0F4C4C]">My Complaints</h1>
          <p className="text-sm text-[#4B5563]">Your filed complaints and their live status.</p>
        </div>
        <Link
          href="/submit"
          className="px-4 py-2.5 text-sm font-semibold text-white bg-[#B5502B] hover:bg-[#9E4322] rounded min-h-[44px] inline-flex items-center self-start"
        >
          File a complaint
        </Link>
      </div>

      {loading && <LoadingSkeleton rows={3} />}
      {!loading && error && <ErrorAlert message={error} onRetry={retry} />}
      {!loading && !error && items.length === 0 && (
        <EmptyState
          title="You have not filed any complaints yet"
          description="Submit your first civic grievance to track its SLA and department."
          actionLabel="File a complaint"
          actionHref="/submit"
        />
      )}

      {!loading && !error && items.length > 0 && (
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
                {c.department} · {c.zone} ({c.ward}) · SLA due: <span className="font-mono-code">{formatIst(c.slaDueAt)}</span>
              </p>
              {c.status === "RESOLUTION_PROPOSED" && (
                <div className="pt-2 border-t border-[#E5E7EB] flex flex-wrap gap-2">
                  <button
                    type="button"
                    disabled={pending}
                    onClick={() => open("accept", c.referenceId)}
                    aria-label={`Accept and rate the fix for ${c.referenceId}`}
                    className="px-4 py-2 text-xs font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px] disabled:opacity-60"
                  >
                    Accept &amp; Rate Fix
                  </button>
                  <button
                    type="button"
                    disabled={pending}
                    onClick={() => open("reopen", c.referenceId)}
                    aria-label={`Reopen ${c.referenceId}, the issue is not fixed`}
                    className="px-4 py-2 text-xs font-semibold text-[#A8481F] border border-[#E5E7EB] rounded min-h-[44px] disabled:opacity-60"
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

      {dialog && (
        <div className="fixed inset-0 bg-black/40 flex items-center justify-center p-4 z-40">
          <div role="dialog" aria-modal="true" aria-labelledby="dlg-title" className="bg-white border border-[#E5E7EB] p-6 rounded max-w-sm w-full space-y-4">
            <h3 id="dlg-title" className="font-bold text-lg text-[#0F4C4C]">
              {dialog.kind === "accept" ? "Verify Resolution" : "Reopen Complaint"}
            </h3>
            {dialog.kind === "accept" ? (
              <>
                <label htmlFor="rating" className="text-sm text-[#4B5563] block">Rate the resolution for {dialog.refId}:</label>
                <select
                  id="rating"
                  value={rating}
                  onChange={(e) => setRating(Number(e.target.value))}
                  className="w-full px-3 py-2 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
                >
                  {[5, 4, 3, 2, 1].map((n) => (
                    <option key={n} value={n}>{n} / 5</option>
                  ))}
                </select>
              </>
            ) : (
              <>
                <label htmlFor="reason" className="text-sm text-[#4B5563] block">What is still wrong with {dialog.refId}?</label>
                <textarea
                  id="reason"
                  rows={4}
                  maxLength={1000}
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                  className="w-full px-3 py-2 border border-[#E5E7EB] rounded text-sm"
                />
              </>
            )}
            <div className="flex justify-end gap-2">
              <button
                type="button"
                disabled={pending}
                onClick={() => setDialog(null)}
                className="px-4 py-2 text-sm border border-[#E5E7EB] rounded min-h-[44px]"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={pending}
                onClick={() => void confirm()}
                className="px-4 py-2 text-sm font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px] disabled:opacity-60"
              >
                {pending ? "Saving..." : dialog.kind === "accept" ? "Confirm Closure" : "Reopen"}
              </button>
            </div>
          </div>
        </div>
      )}
      <Toast message={toastMessage} />
    </div>
  );
}
