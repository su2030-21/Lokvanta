"use client";

import { useCallback, useEffect, useState } from "react";
import { getStaffQueue, updateComplaintStatus, ApiClientError } from "@/lib/api";
import type { ComplaintItem } from "@/lib/types";
import { StatusBadge, LoadingSkeleton, EmptyState, ErrorAlert } from "@/components/state-views";

export default function StaffPage() {
  const [queue, setQueue] = useState<ComplaintItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await getStaffQueue();
      setQueue(data);
    } catch (err) {
      if (err instanceof ApiClientError && (err.status === 401 || err.status === 403)) {
        setError("Staff access requires signing in as an Officer, Supervisor, or Admin.");
      } else {
        setError(err instanceof ApiClientError ? err.message : "Failed to load staff queue.");
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function handleStatus(refId: string, status: ComplaintItem["status"]) {
    try {
      await updateComplaintStatus(refId, { status, remarks: `Updated to ${status}` });
      await load();
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Could not update status.");
    }
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F4C4C]">Staff SLA Queue (Officer &amp; Supervisor)</h1>
        <p className="text-sm text-[#4B5563] mt-1">
          Connected to Spring Boot REST API — triage SLA-ordered complaints.
        </p>
      </div>

      {loading && <LoadingSkeleton rows={3} />}
      {!loading && error && <ErrorAlert message={error} onRetry={() => void load()} />}
      {!loading && !error && queue.length === 0 && (
        <EmptyState
          title="No active complaints in your queue"
          description="All assigned tickets are currently resolved."
        />
      )}

      {!loading && !error && queue.length > 0 && (
        <div className="bg-white border border-[#E5E7EB] rounded overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="bg-[#FAF9F6] border-b border-[#E5E7EB]">
              <tr>
                <th className="py-3 px-4 font-semibold">Reference ID</th>
                <th className="py-3 px-4 font-semibold">Issue &amp; Zone</th>
                <th className="py-3 px-4 font-semibold">Status</th>
                <th className="py-3 px-4 font-semibold">SLA Due</th>
                <th className="py-3 px-4 font-semibold">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E5E7EB]">
              {queue.map((c) => (
                <tr key={c.referenceId}>
                  <td className="py-3 px-4 font-mono-code text-xs font-semibold text-[#0F4C4C]">
                    {c.referenceId}
                  </td>
                  <td className="py-3 px-4">
                    <p className="font-medium text-[#111827]">{c.title}</p>
                    <p className="text-xs text-[#4B5563]">{c.zone} · {c.ward}</p>
                  </td>
                  <td className="py-3 px-4">
                    <StatusBadge status={c.status} />
                  </td>
                  <td className="py-3 px-4 font-mono-code text-xs text-[#A8481F]">
                    {c.slaDueAt}
                  </td>
                  <td className="py-3 px-4">
                    <div className="flex flex-wrap gap-1.5">
                      <button
                        type="button"
                        onClick={() => void handleStatus(c.referenceId, "AWAITING_INFORMATION")}
                        className="px-2.5 py-1.5 text-xs font-medium border border-[#E5E7EB] rounded hover:bg-[#FAF9F6]"
                      >
                        Ask Citizen (Pause SLA)
                      </button>
                      <button
                        type="button"
                        onClick={() => void handleStatus(c.referenceId, "RESOLUTION_PROPOSED")}
                        className="px-2.5 py-1.5 text-xs font-semibold text-white bg-[#0F4C4C] rounded"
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
    </div>
  );
}
