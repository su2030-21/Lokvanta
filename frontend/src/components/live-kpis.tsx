"use client";

import { useEffect, useState } from "react";
import { getAnalyticsSummary } from "@/lib/api";
import type { AnalyticsSummary } from "@/lib/types";

/** Real numbers from the API; shows dashes (never invented figures) while loading or when the API is down. */
export function LiveKpis() {
  const [summary, setSummary] = useState<AnalyticsSummary | null>(null);

  useEffect(() => {
    let cancelled = false;
    getAnalyticsSummary()
      .then((s) => { if (!cancelled) setSummary(s); })
      .catch(() => { /* leave the dashes */ });
    return () => { cancelled = true; };
  }, []);

  const sla = summary && summary.resolvedComplaints > 0
    ? `${((summary.withinSlaCount / summary.resolvedComplaints) * 100).toFixed(1)}%` : "—";
  const esc = summary && summary.totalComplaints > 0
    ? `${((summary.escalatedCount / summary.totalComplaints) * 100).toFixed(1)}%` : "—";
  const kpis = [
    { label: "Complaints filed", value: summary ? summary.totalComplaints.toLocaleString("en-IN") : "—", sub: "All time" },
    { label: "Resolved within SLA", value: sla, sub: "Of resolved complaints" },
    { label: "Escalation rate", value: esc, sub: "Level 1 and 2 combined" },
    { label: "Citizen satisfaction", value: summary && summary.avgSatisfaction > 0 ? `${summary.avgSatisfaction} / 5` : "—", sub: "From verified closures" },
  ];
  return (
    <section className="grid grid-cols-2 lg:grid-cols-4 gap-4" aria-label="Platform metrics">
      {kpis.map((kpi) => (
        <div key={kpi.label} className="bg-white border border-[#E5E7EB] p-4 rounded">
          <p className="text-xs font-medium text-[#4B5563]">{kpi.label}</p>
          <p className="text-2xl font-bold text-[#0F4C4C] mt-1 tabular-nums">{kpi.value}</p>
          <p className="text-xs text-[#4B5563] mt-1">{kpi.sub}</p>
        </div>
      ))}
    </section>
  );
}
