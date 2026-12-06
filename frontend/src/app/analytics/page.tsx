"use client";

import { useCallback, useEffect, useState } from "react";
import { Download } from "lucide-react";
import { getAnalyticsSummary, ApiClientError } from "@/lib/api";
import type { AnalyticsSummary } from "@/lib/types";
import { BBMP_CATEGORIES } from "@/lib/mock-data";
import { LoadingSkeleton, ErrorAlert } from "@/components/state-views";

const API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "";

export default function AnalyticsPage() {
  const [summary, setSummary] = useState<AnalyticsSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await getAnalyticsSummary();
      setSummary(data);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Failed to load analytics.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const slaRate =
    summary && summary.resolvedComplaints > 0
      ? `${((summary.withinSlaCount / summary.resolvedComplaints) * 100).toFixed(1)}%`
      : "—";

  return (
    <div className="space-y-8">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-[#0F4C4C]">Bengaluru Complaints &amp; Admin Analytics</h1>
          <p className="text-xs text-[#4B5563] mt-1">
            Live PostgreSQL KPIs · Connected to REST API (<span className="font-mono-code">/api/v1/public/analytics/summary</span>)
          </p>
        </div>
        <a
          href={`${API_BASE_URL}/api/v1/public/analytics/export.csv`}
          className="px-4 py-2.5 text-sm font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px] inline-flex items-center gap-2 self-start"
        >
          <Download className="w-4 h-4" /> Export CSV
        </a>
      </div>

      {loading && <LoadingSkeleton rows={2} />}
      {!loading && error && <ErrorAlert message={error} onRetry={() => void load()} />}

      {!loading && !error && summary && (
        <>
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="bg-white border border-[#E5E7EB] p-4 rounded">
              <p className="text-xs font-medium text-[#4B5563]">Total Complaints</p>
              <p className="text-2xl font-bold text-[#0F4C4C] mt-1 tabular-nums">{summary.totalComplaints}</p>
            </div>
            <div className="bg-white border border-[#E5E7EB] p-4 rounded">
              <p className="text-xs font-medium text-[#4B5563]">Resolved Within SLA</p>
              <p className="text-2xl font-bold text-[#0F4C4C] mt-1 tabular-nums">{slaRate}</p>
            </div>
            <div className="bg-white border border-[#E5E7EB] p-4 rounded">
              <p className="text-xs font-medium text-[#4B5563]">Escalated Tickets</p>
              <p className="text-2xl font-bold text-[#0F4C4C] mt-1 tabular-nums">{summary.escalatedCount}</p>
            </div>
            <div className="bg-white border border-[#E5E7EB] p-4 rounded">
              <p className="text-xs font-medium text-[#4B5563]">Avg Satisfaction</p>
              <p className="text-2xl font-bold text-[#0F4C4C] mt-1 tabular-nums">{summary.avgSatisfaction} / 5</p>
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <div className="bg-white border border-[#E5E7EB] rounded overflow-hidden">
              <div className="px-4 py-3 border-b border-[#E5E7EB] bg-[#FAF9F6]">
                <h2 className="text-sm font-bold text-[#111827]">Live Complaints by Department</h2>
              </div>
              <table className="w-full text-left text-sm">
                <thead className="border-b border-[#E5E7EB] text-xs text-[#4B5563]">
                  <tr>
                    <th className="py-2.5 px-4">Department</th>
                    <th className="py-2.5 px-4 text-right">Total</th>
                    <th className="py-2.5 px-4 text-right">Closed</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#E5E7EB]">
                  {summary.byDepartment.map((d) => (
                    <tr key={d.department}>
                      <td className="py-2.5 px-4 font-medium">{d.department}</td>
                      <td className="py-2.5 px-4 text-right font-mono-code tabular-nums">{d.total}</td>
                      <td className="py-2.5 px-4 text-right font-mono-code text-[#0F4C4C]">{d.closed}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="bg-white border border-[#E5E7EB] rounded overflow-hidden">
              <div className="px-4 py-3 border-b border-[#E5E7EB] bg-[#FAF9F6]">
                <h2 className="text-sm font-bold text-[#111827]">Department SLA Targets (BBMP Categories)</h2>
              </div>
              <table className="w-full text-left text-sm">
                <thead className="border-b border-[#E5E7EB] text-xs text-[#4B5563]">
                  <tr>
                    <th className="py-2.5 px-4">Category</th>
                    <th className="py-2.5 px-4">Department</th>
                    <th className="py-2.5 px-4 text-right">SLA</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#E5E7EB]">
                  {BBMP_CATEGORIES.map((c) => (
                    <tr key={c.id}>
                      <td className="py-2.5 px-4 font-medium">{c.name}</td>
                      <td className="py-2.5 px-4 text-[#4B5563]">{c.dept}</td>
                      <td className="py-2.5 px-4 text-right font-mono-code">{c.slaHours}h</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}
    </div>
  );
}
