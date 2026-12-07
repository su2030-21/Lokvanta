"use client";

import { useRef, useState } from "react";
import Link from "next/link";
import { CheckCircle2 } from "lucide-react";
import { BBMP_CATEGORIES, BBMP_ZONES } from "@/lib/reference";
import { submitComplaint, predictDepartment, ApiClientError } from "@/lib/api";
import { ErrorAlert } from "@/components/state-views";

export default function SubmitPage() {
  const [step, setStep] = useState<1 | 2 | 3 | 4>(1);
  const [categoryCode, setCategoryCode] = useState(BBMP_CATEGORIES[0].id);
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [zone, setZone] = useState(BBMP_ZONES[0]);
  const [ward, setWard] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [suggestion, setSuggestion] = useState<{ id: string; name: string } | null>(null);
  const suggestSeq = useRef(0);
  const [submittedId, setSubmittedId] = useState<string | null>(null);

  const selectedCat = BBMP_CATEGORIES.find((c) => c.id === categoryCode) ?? BBMP_CATEGORIES[0];

  // Best-effort hint. It never changes the selected category by itself, and a response for older text is dropped.
  async function suggestCategory() {
    const text = `${title} ${description}`.trim();
    if (description.trim().length < 10) return;
    const seq = ++suggestSeq.current;
    try {
      const s = await predictDepartment(text);
      if (seq !== suggestSeq.current) return;
      const match = BBMP_CATEGORIES.find((c) => c.id === s.categoryCode);
      setSuggestion(match && match.id !== categoryCode ? { id: match.id, name: match.name } : null);
    } catch {
      /* suggestion is optional */
    }
  }

  function invalidateSuggestion() {
    suggestSeq.current++;
    setSuggestion(null);
  }

  function nextStep() {
    setError(null);
    if (step === 1 && (title.trim().length < 5 || description.trim().length < 10)) {
      setError("Please enter a clear title (min 5 chars) and description (min 10 chars).");
      return;
    }
    if (step === 2 && ward.trim().length < 2) {
      setError("Please enter your ward or street landmark.");
      return;
    }
    setStep((s) => (s < 4 ? ((s + 1) as 1 | 2 | 3 | 4) : s));
  }

  async function handleFinalSubmit() {
    setError(null);
    setSubmitting(true);
    try {
      const idempotencyKey =
        typeof crypto !== "undefined" && "randomUUID" in crypto
          ? crypto.randomUUID()
          : String(Date.now());
      const created = await submitComplaint(
        { categoryCode, zone, ward, title, description },
        idempotencyKey
      );
      setSubmittedId(created.referenceId);
    } catch (err) {
      if (err instanceof ApiClientError && (err.status === 401 || err.status === 403)) {
        setError("Please sign in first on /login before submitting a complaint.");
      } else {
        setError(err instanceof ApiClientError ? err.message : "Submission failed.");
      }
    } finally {
      setSubmitting(false);
    }
  }

  if (submittedId) {
    return (
      <div className="max-w-xl mx-auto bg-white border border-[#E5E7EB] p-6 rounded space-y-4">
        <CheckCircle2 aria-hidden="true" className="w-8 h-8 text-[#0F4C4C]" />
        <h1 className="text-2xl font-bold text-[#0F4C4C]">Complaint Registered</h1>
        <p className="text-sm text-[#4B5563]">
          Your reference ID is <span className="font-mono-code font-bold text-[#111827]">{submittedId}</span>.
        </p>
        <div className="flex flex-wrap gap-3 pt-2">
          <Link
            href="/track"
            className="px-4 py-2.5 text-sm font-semibold text-white bg-[#B5502B] rounded min-h-[44px] inline-flex items-center"
          >
            Track Complaint
          </Link>
          <Link
            href="/citizen"
            className="px-4 py-2.5 text-sm font-semibold text-[#0F4C4C] border border-[#0F4C4C] rounded min-h-[44px] inline-flex items-center"
          >
            Go to Citizen Dashboard
          </Link>
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-2xl mx-auto space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F4C4C]">File a Complaint</h1>
        <p className="text-sm text-[#4B5563] mt-1">Step {step} of 4</p>
      </div>

      <ol className="grid grid-cols-4 gap-2 text-xs font-semibold">
        {["1. What happened", "2. Where", "3. Attachments", "4. Review"].map((label, idx) => (
          <li
            key={label}
            aria-current={step === idx + 1 ? "step" : undefined}
            className={`py-2 px-2 text-center border rounded ${
              step === idx + 1
                ? "bg-[#0F4C4C] text-white border-[#0F4C4C]"
                : step > idx + 1
                ? "bg-[#FAF9F6] text-[#0F4C4C] border-[#0F4C4C]"
                : "bg-white text-[#4B5563] border-[#E5E7EB]"
            }`}
          >
            {label}
          </li>
        ))}
      </ol>

      {error && <ErrorAlert message={error} />}

      <div className="bg-white border border-[#E5E7EB] p-6 rounded space-y-4">
        {step === 1 && (
          <>
            <div>
              <label htmlFor="cat" className="block text-sm font-medium mb-1">BBMP Category</label>
              <select
                id="cat"
                value={categoryCode}
                onChange={(e) => { setCategoryCode(e.target.value); invalidateSuggestion(); }}
                className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px] bg-white"
              >
                {BBMP_CATEGORIES.map((c) => (
                  <option key={c.id} value={c.id}>{c.name} ({c.dept})</option>
                ))}
              </select>
              {suggestion && (
                <p className="mt-2 text-sm text-[#4B5563]" role="status">
                  Suggested: <span className="font-semibold">{suggestion.name}</span>{" "}
                  <button
                    type="button"
                    onClick={() => { setCategoryCode(suggestion.id); setSuggestion(null); }}
                    className="ml-1 px-3 py-1.5 text-xs font-semibold text-[#0F4C4C] border border-[#0F4C4C] rounded min-h-[44px]"
                  >
                    Apply
                  </button>
                </p>
              )}
            </div>
            <div>
              <label htmlFor="title" className="block text-sm font-medium mb-1">Short Title</label>
              <input
                id="title"
                type="text"
                value={title}
                onChange={(e) => { setTitle(e.target.value); invalidateSuggestion(); }}
                placeholder="e.g., Streetlight outage near Indiranagar 100ft Road"
                className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
              />
            </div>
            <div>
              <label htmlFor="desc" className="block text-sm font-medium mb-1">Description</label>
              <textarea
                id="desc"
                rows={4}
                value={description}
                onBlur={() => void suggestCategory()}
                onChange={(e) => { setDescription(e.target.value); invalidateSuggestion(); }}
                placeholder="Describe the issue and exact landmark..."
                className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm"
              />
            </div>
          </>
        )}

        {step === 2 && (
          <>
            <div>
              <label htmlFor="zone" className="block text-sm font-medium mb-1">BBMP Zone</label>
              <select
                id="zone"
                value={zone}
                onChange={(e) => setZone(e.target.value)}
                className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px] bg-white"
              >
                {BBMP_ZONES.map((z) => (
                  <option key={z} value={z}>{z}</option>
                ))}
              </select>
            </div>
            <div>
              <label htmlFor="ward" className="block text-sm font-medium mb-1">Ward / Street Landmark</label>
              <input
                id="ward"
                type="text"
                value={ward}
                onChange={(e) => setWard(e.target.value)}
                placeholder="e.g., Ward 111 - Shantala Nagar, MG Road"
                className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
              />
            </div>
          </>
        )}

        {step === 3 && (
          <div className="border border-[#E5E7EB] bg-[#FAF9F6] p-6 rounded text-center">
            <p className="text-sm text-[#4B5563]">Photo and document attachments are not available yet. Describe the problem in words for now.</p>
          </div>
        )}

        {step === 4 && (
          <dl className="divide-y divide-[#E5E7EB] text-sm">
            <div className="py-2 flex justify-between gap-4"><dt className="text-[#4B5563]">Category</dt><dd className="font-semibold">{selectedCat.name}</dd></div>
            <div className="py-2 flex justify-between gap-4"><dt className="text-[#4B5563]">Title</dt><dd className="font-semibold">{title}</dd></div>
            <div className="py-2 flex justify-between gap-4"><dt className="text-[#4B5563]">Zone / Ward</dt><dd className="font-semibold">{zone} · {ward}</dd></div>
          </dl>
        )}

        <div className="flex justify-between pt-4 border-t border-[#E5E7EB]">
          <button
            type="button"
            disabled={step === 1}
            onClick={() => setStep((s) => (s > 1 ? ((s - 1) as 1 | 2 | 3 | 4) : s))}
            className="px-4 py-2.5 text-sm font-semibold border border-[#E5E7EB] rounded min-h-[44px] disabled:opacity-40"
          >
            Back
          </button>
          {step < 4 ? (
            <button
              type="button"
              onClick={nextStep}
              className="px-5 py-2.5 text-sm font-semibold text-white bg-[#0F4C4C] rounded min-h-[44px]"
            >
              Continue
            </button>
          ) : (
            <button
              type="button"
              disabled={submitting}
              onClick={handleFinalSubmit}
              className="px-5 py-2.5 text-sm font-semibold text-white bg-[#B5502B] hover:bg-[#9E4322] rounded min-h-[44px] disabled:opacity-60"
            >
              {submitting ? "Submitting..." : "Submit Complaint"}
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
