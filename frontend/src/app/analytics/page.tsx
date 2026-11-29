"use client";

import { Download } from "lucide-react";
import { MOCK_ANALYTICS, BBMP_CATEGORIES } from "@/lib/mock-data";

export default function AnalyticsPage() {
  function exportCsv() {
    const header = "Zone,Total Complaints,Closed %\n";
    const rows = MOCK_ANALYTICS.zoneBreakdown.map((z) => `${z.zone},${z.total},${z.closedPct}`).join("\n");
    const blob = new Blob([header + rows], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "lokvanta-bbmp-zone-report.csv";
    a.click();
    URL.revokeObjectURL(url);
  }

  return (
    <div className="space-y-8">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-[#0F4C4C]">Bengaluru Complaints &amp; Admin Analytics</h1>
          <p className="text-xs text-[#4B5563] mt-1">
            BBMP Historical Benchmark (1,230,890 rows, data up to 21 Aug 2026) · Mock Skeleton View
          </p>
        </div>
        <button
          type="button"
          onClick={exportCsv}
          className="px-4 py-2.5 text-sm font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px] inline-flex items-center gap-2 self-start"
        >
          <Download className="w-4 h-4" /> Export CSV
        </button>
      </div>

      {/* KPI Strip */}
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        {MOCK_ANALYTICS.kpis.map((kpi) => (
          <div key={kpi.label} className="bg-white border border-[#E5E7EB] p-4 rounded">
            <p className="text-xs font-medium text-[#4B5563]">{kpi.label}</p>
            <p className="text-2xl font-bold text-[#0F4C4C] mt-1 tabular-nums">{kpi.value}</p>
            <p className="text-xs text-[#4B5563] mt-1">{kpi.sub}</p>
          </div>
        ))}
      </div>

      {/* Zone Breakdown Table */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="bg-white border border-[#E5E7EB] rounded overflow-hidden">
          <div className="px-4 py-3 border-b border-[#E5E7EB] bg-[#FAF9F6]">
            <h2 className="text-sm font-bold text-[#111827]">Complaints by BBMP Zone</h2>
          </div>
          <table className="w-full text-left text-sm">
            <thead className="border-b border-[#E5E7EB] text-xs text-[#4B5563]">
              <tr>
                <th className="py-2.5 px-4">Zone</th>
                <th className="py-2.5 px-4 text-right">Total</th>
                <th className="py-2.5 px-4 text-right">Closed %</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E5E7EB]">
              {MOCK_ANALYTICS.zoneBreakdown.map((z) => (
                <tr key={z.zone}>
                  <td className="py-2.5 px-4 font-medium">{z.zone}</td>
                  <td className="py-2.5 px-4 text-right font-mono-code tabular-nums">{z.total.toLocaleString()}</td>
                  <td className="py-2.5 px-4 text-right font-mono-code text-[#0F4C4C]">{z.closedPct}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {/* Department SLA Directory */}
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
    </div>
  );
}
