"use client";

import { Suspense, useEffect, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { authAction, ApiClientError } from "@/lib/api";

function Verifier() {
  const token = useSearchParams().get("token");
  const [message, setMessage] = useState("Verifying your email...");

  useEffect(() => {
    (token ? authAction("verify-email", { token }) : Promise.reject(new Error("incomplete")))
      .then(() => setMessage("Your email is verified. You will now receive complaint updates."))
      .catch((err) => setMessage(err instanceof ApiClientError ? err.message : "This verification link is incomplete."));
  }, [token]);

  return <p className="text-sm text-[#111827]" role="status">{message}</p>;
}

export default function VerifyEmailPage() {
  return (
    <div className="max-w-md mx-auto bg-white border border-[#E5E7EB] p-6 rounded space-y-3">
      <h1 className="text-2xl font-bold text-[#0F4C4C]">Email verification</h1>
      <Suspense fallback={<p className="text-sm">Loading...</p>}>
        <Verifier />
      </Suspense>
      <Link href="/login" className="text-sm text-[#0F4C4C] underline">Go to sign in</Link>
    </div>
  );
}
