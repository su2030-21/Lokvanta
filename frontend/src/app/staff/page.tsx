"use client";

import { useCallback, useEffect, useState } from "react";
import { getStaffQueue, updateComplaintStatus, ApiClientError } from "@/lib/api";
import type { ComplaintItem } from "@/lib/types";
import { formatIst } from "@/lib/format";
import { useLiveUpdates } from "@/lib/use-live-updates";
import { StatusBadge, LoadingSkeleton, EmptyState, ErrorAlert } from "@/components/state-views";
import { Toast, useToast } from "@/components/toast";

type Action = { refId: string; status: "AWAITING_INFORMATION" | "RESOLUTION_PROPOSED" } | null;

export default function StaffPage() {
  const [queue, setQueue] = useState<ComplaintItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [action, setAction] = useState<Action>(null);
  const [message, setMessage] = useState("");
  const [pending, setPending] = useState(false);
  const { message: toastMessage, show: showToast } = useToast();

  // A failed background refresh keeps the old queue and only shows a toast.
  const load = useCallback((silent: boolean) =>
    getStaffQueue()
      .then((data) => { setQueue(data); setError(null); })
      .catch((err) => {
        if (silent) {
          showToast("Could not refresh the queue. Showing the last loaded data.");
        } else if (err instanceof ApiClientError && (err.status === 401 || err.status === 403)) {
          setError("Staff access requires signing in as an Officer, Supervisor, or Admin.");
        } else {
          setError(err instanceof ApiClientError ? err.message : "Failed to load staff queue.");
        }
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

  function openAction(refId: string, status: "AWAITING_INFORMATION" | "RESOLUTION_PROPOSED") {
    setMessage("");
    setAction({ refId, status });
  }

  async function submitAction() {
    if (!action || pending) return;
    if (action.status === "AWAITING_INFORMATION" && message.trim().length < 5) {
      showToast("Tell the citizen what you need (at least 5 characters).");
      return;
    }
    setPending(true);
    try {
      await updateComplaintStatus(action.refId, {
        status: action.status,
        publicNote: message.trim() || undefined,
      });
      setAction(null);
      await load(true);
    } catch (err) {
      showToast(err instanceof ApiClientError ? err.message : "Could not update status.");
    } finally {
      setPending(false);
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F4C4C]">Staff SLA Queue (Officer &amp; Supervisor)</h1>
        <p className="text-sm text-[#4B5563] mt-1">Triage SLA-ordered complaints for your department.</p>
      </div>

      {loading && <LoadingSkeleton rows={3} />}
      {!loading && error && <ErrorAlert message={error} onRetry={retry} />}
      {!loading && !error && queue.length === 0 && (
        <EmptyState title="No active complaints in your queue" description="All assigned tickets are currently resolved." />
      )}

      {!loading && !error && queue.length > 0 && (
        <div className="bg-white border border-[#E5E7EB] rounded overflow-x-auto">
          <table className="w-full text-left text-sm">
            <caption className="sr-only">Active complaints ordered by SLA due date</caption>
            <thead className="bg-[#FAF9F6] border-b border-[#E5E7EB]">
              <tr>
                <th scope="col" className="py-3 px-4 font-semibold">Reference ID</th>
                <th scope="col" className="py-3 px-4 font-semibold">Issue &amp; Zone</th>
                <th scope="col" className="py-3 px-4 font-semibold">Status</th>
                <th scope="col" className="py-3 px-4 font-semibold">SLA Due</th>
                <th scope="col" className="py-3 px-4 font-semibold">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E5E7EB]">
              {queue.map((c) => (
                <tr key={c.referenceId}>
                  <td className="py-3 px-4 font-mono-code text-xs font-semibold text-[#0F4C4C]">{c.referenceId}</td>
                  <td className="py-3 px-4">
                    <p className="font-medium text-[#111827]">{c.title}</p>
                    <p className="text-xs text-[#4B5563]">{c.zone} · {c.ward}</p>
                  </td>
                  <td className="py-3 px-4"><StatusBadge status={c.status} /></td>
                  <td className="py-3 px-4 font-mono-code text-xs text-[#A8481F]">{formatIst(c.slaDueAt)}</td>
                  <td className="py-3 px-4">
                    <div className="flex flex-wrap gap-1.5">
                      <button
                        type="button"
                        disabled={pending}
                        onClick={() => openAction(c.referenceId, "AWAITING_INFORMATION")}
                        aria-label={`Ask the citizen for information on ${c.referenceId} and pause the SLA`}
                        className="px-2.5 py-1.5 text-xs font-medium border border-[#E5E7EB] rounded hover:bg-[#FAF9F6] min-h-[44px] disabled:opacity-60"
                      >
                        Ask Citizen (Pause SLA)
                      </button>
                      <button
                        type="button"
                        disabled={pending}
                        onClick={() => openAction(c.referenceId, "RESOLUTION_PROPOSED")}
                        aria-label={`Propose a fix for ${c.referenceId}`}
                        className="px-2.5 py-1.5 text-xs font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px] disabled:opacity-60"
                      >
                        Propose Fix
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {action && (
        <div className="fixed inset-0 bg-black/40 flex items-center justify-center p-4 z-40">
          <div role="dialog" aria-modal="true" aria-labelledby="act-title" className="bg-white border border-[#E5E7EB] p-6 rounded max-w-md w-full space-y-4">
            <h3 id="act-title" className="font-bold text-lg text-[#0F4C4C]">
              {action.status === "AWAITING_INFORMATION" ? "Ask the citizen" : "Propose a fix"} · {action.refId}
            </h3>
            <label htmlFor="msg" className="text-sm text-[#4B5563] block">
              {action.status === "AWAITING_INFORMATION"
                ? "What do you need from the citizen? They will see this message."
                : "Optional note for the citizen about what was done."}
            </label>
            <textarea
              id="msg"
              rows={4}
              maxLength={500}
              value={message}
              onChange={(e) => setMessage(e.target.value)}
              className="w-full px-3 py-2 border border-[#E5E7EB] rounded text-sm"
            />
            <div className="flex justify-end gap-2">
              <button type="button" disabled={pending} onClick={() => setAction(null)} className="px-4 py-2 text-sm border border-[#E5E7EB] rounded min-h-[44px]">
                Cancel
              </button>
              <button type="button" disabled={pending} onClick={() => void submitAction()} className="px-4 py-2 text-sm font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px] disabled:opacity-60">
                {pending ? "Saving..." : "Send"}
              </button>
            </div>
          </div>
        </div>
      )}
      <Toast message={toastMessage} />
    </div>
  );
}
