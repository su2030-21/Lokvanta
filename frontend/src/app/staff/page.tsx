"use client";

import { useState } from "react";
import { MOCK_COMPLAINTS, type Complaint } from "@/lib/mock-data";
import { StatusBadge } from "@/components/state-views";

export default function StaffPage() {
  const [queue, setQueue] = useState<Complaint[]>(MOCK_COMPLAINTS);

  function updateStatus(refId: string, status: Complaint["status"]) {
    setQueue((prev) => prev.map((c) => (c.referenceId === refId ? { ...c, status } : c)));
  }

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F4C4C]">Staff SLA Queue (Officer &amp; Supervisor)</h1>
        <p className="text-sm text-[#4B5563] mt-1">
          Triage assigned complaints, pause SLA on clarification, or propose resolution with proof.
        </p>
      </div>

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
                      onClick={() => updateStatus(c.referenceId, "AWAITING_INFORMATION")}
                      className="px-2.5 py-1.5 text-xs font-medium border border-[#E5E7EB] rounded hover:bg-[#FAF9F6]"
                    >
                      Ask Citizen (Pause SLA)
                    </button>
                    <button
                      type="button"
                      onClick={() => updateStatus(c.referenceId, "RESOLUTION_PROPOSED")}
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
    </div>
  );
}
