"use client";

import Link from "next/link";
import { AlertTriangle, Inbox } from "lucide-react";
import type { ComplaintStatus } from "@/lib/mock-data";

export function StatusBadge({ status }: { status: ComplaintStatus }) {
  const styles: Record<ComplaintStatus, string> = {
    SUBMITTED: "bg-slate-100 text-slate-800 border-slate-300",
    ASSIGNED: "bg-sky-50 text-sky-900 border-sky-200",
    IN_PROGRESS: "bg-amber-50 text-amber-900 border-amber-200",
    AWAITING_INFORMATION: "bg-orange-50 text-orange-900 border-orange-300",
    RESOLUTION_PROPOSED: "bg-teal-50 text-[#0F4C4C] border-teal-300",
    RESOLVED: "bg-emerald-50 text-emerald-900 border-emerald-300",
    REOPENED: "bg-rose-50 text-rose-900 border-rose-300",
  };

  return (
    <span className={`inline-flex items-center px-2.5 py-0.5 text-xs font-semibold border rounded ${styles[status]}`}>
      {status.replaceAll("_", " ")}
    </span>
  );
}

export function LoadingSkeleton({ rows = 3 }: { rows?: number }) {
  return (
    <div className="space-y-3" aria-busy="true" aria-label="Loading content">
      {Array.from({ length: rows }).map((_, i) => (
        <div key={i} className="bg-white border border-[#E5E7EB] p-4 rounded animate-pulse">
          <div className="h-4 bg-gray-200 rounded w-1/3 mb-3" />
          <div className="h-3 bg-gray-200 rounded w-3/4 mb-2" />
          <div className="h-3 bg-gray-200 rounded w-1/2" />
        </div>
      ))}
    </div>
  );
}

export function EmptyState({
  title,
  description,
  actionLabel,
  actionHref,
}: {
  title: string;
  description: string;
  actionLabel?: string;
  actionHref?: string;
}) {
  return (
    <div className="bg-white border border-[#E5E7EB] p-8 rounded text-center">
      <Inbox aria-hidden="true" className="w-8 h-8 text-[#4B5563] mx-auto mb-3" />
      <h3 className="text-base font-semibold text-[#111827]">{title}</h3>
      <p className="text-sm text-[#4B5563] mt-1 max-w-md mx-auto">{description}</p>
      {actionLabel && actionHref && (
        <Link
          href={actionHref}
          className="inline-flex items-center mt-4 px-4 py-2.5 text-sm font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px]"
        >
          {actionLabel}
        </Link>
      )}
    </div>
  );
}

export function ErrorAlert({
  message,
  onRetry,
  id,
}: {
  message: string;
  onRetry?: () => void;
  id?: string;
}) {
  return (
    <div id={id} role="alert" aria-live="assertive" className="bg-rose-50 border border-rose-300 p-4 rounded flex flex-col sm:flex-row sm:items-center justify-between gap-3">
      <div className="flex items-start gap-2.5 text-sm text-rose-900">
        <AlertTriangle aria-hidden="true" className="w-5 h-5 shrink-0 mt-0.5 text-rose-700" />
        <span>{message}</span>
      </div>
      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="px-3.5 py-2 text-xs font-semibold text-rose-900 bg-white border border-rose-300 rounded min-h-[44px] shrink-0"
        >
          Retry
        </button>
      )}
    </div>
  );
}
