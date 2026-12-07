"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { authAction, ApiClientError } from "@/lib/api";
import { ErrorAlert } from "@/components/state-views";

const MIN_PASSWORD = 12;

/** No token in the URL: ask for a reset email. With ?token=...: choose a new password. */
function ResetForm() {
  const token = useSearchParams().get("token");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [done, setDone] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    if (token && password.length < MIN_PASSWORD) {
      setError(`Choose a password of at least ${MIN_PASSWORD} characters.`);
      return;
    }
    setLoading(true);
    try {
      if (token) await authAction("reset-password", { token, newPassword: password });
      else await authAction("forgot-password", { email });
      setDone(true);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Something went wrong. Try again.");
    } finally {
      setLoading(false);
    }
  }

  const inputClass = "w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]";

  return (
    <div className="max-w-md mx-auto bg-white border border-[#E5E7EB] p-6 rounded space-y-5">
      <h1 className="text-2xl font-bold text-[#0F4C4C]">{token ? "Choose a new password" : "Reset your password"}</h1>
      {error && <ErrorAlert message={error} />}
      {done ? (
        <p className="text-sm text-[#111827]">
          {token
            ? "Your password was changed. Sign in with the new password."
            : "If an account exists for that email, a reset link is on its way. It works for 30 minutes."}{" "}
          <Link href="/login" className="text-[#0F4C4C] underline">Back to sign in</Link>
        </p>
      ) : (
        <form onSubmit={handleSubmit} className="space-y-4">
          {token ? (
            <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="new-password"
              placeholder={`New password (min ${MIN_PASSWORD} characters)`} aria-label="New password" className={inputClass} />
          ) : (
            <input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email"
              placeholder="Your account email" aria-label="Email" className={inputClass} />
          )}
          <button type="submit" disabled={loading} className="w-full bg-[#0F4C4C] text-white py-2.5 rounded text-sm font-semibold min-h-[44px]">
            {loading ? "Submitting..." : token ? "Change password" : "Send reset link"}
          </button>
        </form>
      )}
    </div>
  );
}

export default function ResetPasswordPage() {
  return (
    <Suspense fallback={<p className="text-sm text-center">Loading...</p>}>
      <ResetForm />
    </Suspense>
  );
}
