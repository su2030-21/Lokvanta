"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { loginWithEmail, registerCitizen, sendPhoneOtp, ApiClientError } from "@/lib/api";
import { ErrorAlert } from "@/components/state-views";

export default function LoginPage() {
  const router = useRouter();
  const [mode, setMode] = useState<"login" | "otp" | "register">("login");
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [phone, setPhone] = useState("");
  const [consent, setConsent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setInfo(null);

    if (mode === "register" && !consent) {
      setError("You must accept the DPDP Act 2023 privacy notice to register.");
      return;
    }
    if (mode !== "otp" && (!email.includes("@") || password.length < 10)) {
      setError("Enter a valid email and a password of at least 10 characters.");
      return;
    }
    if (mode === "otp" && phone.trim().length < 10) {
      setError("Enter a valid 10-digit mobile number.");
      return;
    }

    setLoading(true);
    try {
      if (mode === "otp") {
        await sendPhoneOtp(phone);
        setInfo("OTP requested. Check your phone (requires Twilio Verify credentials in backend .env).");
      } else if (mode === "register") {
        await registerCitizen({ name, email, phone, password, dpdpConsent: consent });
        await loginWithEmail({ email, password });
        router.push("/citizen");
      } else {
        const auth = await loginWithEmail({ email, password });
        router.push(auth.role === "CITIZEN" ? "/citizen" : "/staff");
      }
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Authentication failed.");
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="max-w-md mx-auto bg-white border border-[#E5E7EB] p-6 rounded space-y-5">
      <div>
        <h1 className="text-2xl font-bold text-[#0F4C4C]">Sign in to Lokvanta</h1>
        <p className="text-xs text-[#4B5563] mt-1">
          Connected to Spring Boot REST API (BCrypt + Session Cookie + Rate Limiting).
        </p>
      </div>

      <div className="grid grid-cols-3 gap-1 bg-[#FAF9F6] p-1 border border-[#E5E7EB] rounded text-xs font-semibold">
        {(
          [
            { id: "login", label: "Email" },
            { id: "otp", label: "Phone OTP" },
            { id: "register", label: "Register" },
          ] as const
        ).map((tab) => (
          <button
            key={tab.id}
            type="button"
            onClick={() => {
              setMode(tab.id);
              setError(null);
              setInfo(null);
            }}
            className={`py-2 rounded min-h-[40px] ${
              mode === tab.id ? "bg-[#0F4C4C] text-white" : "text-[#4B5563]"
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {error && <ErrorAlert message={error} />}
      {info && (
        <div className="bg-teal-50 border border-teal-300 p-3 rounded text-xs text-[#0F4C4C]">
          {info}
        </div>
      )}

      <form onSubmit={handleSubmit} className="space-y-4">
        {mode === "register" && (
          <div>
            <label htmlFor="name" className="block text-sm font-medium text-[#111827] mb-1">
              Full Name
            </label>
            <input
              id="name"
              type="text"
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Ananya Deshmukh"
              className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
            />
          </div>
        )}

        {mode === "otp" ? (
          <div>
            <label htmlFor="phone" className="block text-sm font-medium text-[#111827] mb-1">
              Mobile Number (Twilio Verify)
            </label>
            <input
              id="phone"
              type="tel"
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              placeholder="+91 98450 11234"
              className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
            />
          </div>
        ) : (
          <>
            <div>
              <label htmlFor="email" className="block text-sm font-medium text-[#111827] mb-1">
                Email Address
              </label>
              <input
                id="email"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="ananya@example.in"
                className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
              />
            </div>
            <div>
              <label htmlFor="password" className="block text-sm font-medium text-[#111827] mb-1">
                Password
              </label>
              <input
                id="password"
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Minimum 10 characters"
                className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
              />
            </div>
          </>
        )}

        {mode === "register" && (
          <label className="flex items-start gap-2.5 text-xs text-[#4B5563] cursor-pointer">
            <input
              type="checkbox"
              checked={consent}
              onChange={(e) => setConsent(e.target.checked)}
              className="mt-0.5 w-4 h-4 accent-[#0F4C4C]"
            />
            <span>
              I consent to Lokvanta processing my complaint details under the Digital Personal Data Protection (DPDP) Act 2023.
            </span>
          </label>
        )}

        <button
          type="submit"
          disabled={loading}
          className="w-full py-3 text-sm font-semibold text-white bg-[#B5502B] hover:bg-[#9E4322] rounded min-h-[44px] disabled:opacity-60"
        >
          {loading
            ? "Submitting..."
            : mode === "otp"
            ? "Send OTP via Twilio"
            : mode === "register"
            ? "Create Citizen Account"
            : "Sign in"}
        </button>
      </form>
    </div>
  );
}
