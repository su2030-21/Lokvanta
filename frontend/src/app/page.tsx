import Link from "next/link";
import { ArrowRight, Clock, ShieldAlert, CheckCircle2 } from "lucide-react";
import { SLA_TABLE } from "@/lib/reference";
import { LiveKpis } from "@/components/live-kpis";

export default function HomePage() {
  return (
    <div className="space-y-10">
      {/* Hero */}
      <section className="bg-white border border-[#E5E7EB] p-6 sm:p-10 rounded">
        <p className="text-xs font-semibold uppercase tracking-wider text-[#A8481F]">
          Track every complaint to a named owner and a due date
        </p>
        <h1 className="text-3xl sm:text-4xl font-bold text-[#0F4C4C] mt-2 max-w-2xl leading-tight">
          Transparent civic grievance resolution, backed by honest SLAs.
        </h1>
        <p className="text-[#4B5563] mt-3 max-w-xl text-base">
          Register municipal or consumer complaints, follow live progress, and verify the fix before any ticket is closed.
        </p>
        <div className="mt-6 flex flex-wrap gap-3">
          <Link
            href="/submit"
            className="px-5 py-3 text-sm font-semibold text-white bg-[#B5502B] hover:bg-[#9E4322] rounded min-h-[44px] inline-flex items-center gap-2"
          >
            File a complaint <ArrowRight aria-hidden="true" className="w-4 h-4" />
          </Link>
          <Link
            href="/track"
            className="px-5 py-3 text-sm font-semibold text-[#0F4C4C] bg-white border border-[#0F4C4C] hover:bg-[#FAF9F6] rounded min-h-[44px] inline-flex items-center"
          >
            Track by ID
          </Link>
        </div>
      </section>

      {/* How a complaint moves */}
      <section aria-labelledby="how-it-works">
        <h2 id="how-it-works" className="text-xl font-bold text-[#111827] mb-4">
          How a complaint moves
        </h2>
        <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
          <div className="bg-white border border-[#E5E7EB] p-5 rounded">
            <Clock aria-hidden="true" className="w-5 h-5 text-[#0F4C4C] mb-2" />
            <h3 className="font-semibold text-[#111827]">1. Assigned with SLA Clock</h3>
            <p className="text-sm text-[#4B5563] mt-1">
              Every ticket receives an ID (<span className="font-mono-code">LKV-2026-...</span>) and a business-hours deadline.
            </p>
          </div>
          <div className="bg-white border border-[#E5E7EB] p-5 rounded">
            <ShieldAlert aria-hidden="true" className="w-5 h-5 text-[#A8481F] mb-2" />
            <h3 className="font-semibold text-[#111827]">2. Auto-Escalates on Breach</h3>
            <p className="text-sm text-[#4B5563] mt-1">
              If an officer misses the SLA, it escalates automatically to Supervisor (Level 1) and Admin (Level 2).
            </p>
          </div>
          <div className="bg-white border border-[#E5E7EB] p-5 rounded">
            <CheckCircle2 aria-hidden="true" className="w-5 h-5 text-[#0F4C4C] mb-2" />
            <h3 className="font-semibold text-[#111827]">3. Citizen-Verified Closure</h3>
            <p className="text-sm text-[#4B5563] mt-1">
              Officers cannot self-close. You accept and rate the fix (1–5) or reopen it.
            </p>
          </div>
        </div>
      </section>

      {/* SLA Due-Date Table */}
      <section aria-labelledby="sla-table">
        <div className="flex items-center justify-between mb-3">
          <h2 id="sla-table" className="text-xl font-bold text-[#111827]">
            Service Level Agreement (SLA) Due Dates
          </h2>
          <Link href="/analytics" className="text-sm font-medium text-[#A8481F] hover:underline">
            View BBMP analytics →
          </Link>
        </div>
        <div className="bg-white border border-[#E5E7EB] rounded overflow-x-auto">
          <table className="w-full text-left text-sm">
            <caption className="sr-only">Target resolution time by priority</caption>
            <thead className="bg-[#FAF9F6] border-b border-[#E5E7EB] text-[#111827]">
              <tr>
                <th scope="col" className="py-3 px-4 font-semibold">Priority</th>
                <th scope="col" className="py-3 px-4 font-semibold">Typical Issues</th>
                <th scope="col" className="py-3 px-4 font-semibold">Target Resolution</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#E5E7EB]">
              {SLA_TABLE.map((row) => (
                <tr key={row.priority}>
                  <td className="py-3 px-4 font-mono-code font-semibold text-[#0F4C4C]">{row.priority}</td>
                  <td className="py-3 px-4 text-[#4B5563]">{row.examples}</td>
                  <td className="py-3 px-4 font-mono-code text-[#111827]">{row.sla}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      <LiveKpis />
    </div>
  );
}
