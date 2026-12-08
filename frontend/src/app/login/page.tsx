"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { loginWithEmail, registerCitizen, warmUpApi, ApiClientError } from "@/lib/api";
import { ErrorAlert } from "@/components/state-views";

const MIN_REGISTER_PASSWORD = 12;

export default function LoginPage() {
  const router = useRouter();
  const [mode, setMode] = useState<"login" | "register">("login");
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [phone, setPhone] = useState("");
  const [consent, setConsent] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    warmUpApi();
  }, []);

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);

    if (!email.includes("@") || password.length === 0) {
      setError("Enter a valid email and your password.");
      return;
    }
    if (mode === "register") {
      if (password.length < MIN_REGISTER_PASSWORD) {
        setError(`Choose a password of at least ${MIN_REGISTER_PASSWORD} characters.`);
        return;
      }
      if (!consent) {
        setError("You must accept the DPDP Act 2023 privacy notice to register.");
        return;
      }
    }

    setLoading(true);
    try {
      if (mode === "register") {
        await registerCitizen({ name, email, phone: phone.trim() || undefined, password, dpdpConsent: consent });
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
      <h1 className="text-2xl font-bold text-[#0F4C4C]">Sign in to Lokvanta</h1>

      <div className="grid grid-cols-2 gap-1 bg-[#FAF9F6] p-1 border border-[#E5E7EB] rounded text-xs font-semibold">
        {(
          [
            { id: "login", label: "Email" },
            { id: "register", label: "Register" },
          ] as const
        ).map((tab) => (
          <button
            key={tab.id}
            type="button"
            onClick={() => {
              setMode(tab.id);
              setError(null);
            }}
            className={`py-2 rounded min-h-[40px] ${
              mode === tab.id ? "bg-[#0F4C4C] text-white" : "text-[#4B5563]"
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {error && <ErrorAlert id="auth-error" message={error} />}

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

        <div>
          <label htmlFor="email" className="block text-sm font-medium text-[#111827] mb-1">
            Email Address
          </label>
          <input
            id="email"
            type="email"
            aria-describedby={error ? "auth-error" : undefined}
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="ananya@example.in"
            className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
          />
        </div>

        {mode === "register" && (
          <div>
            <label htmlFor="phone" className="block text-sm font-medium text-[#111827] mb-1">
              Mobile Number <span className="font-normal text-[#4B5563]">(optional)</span>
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
        )}

        <div>
          <label htmlFor="password" className="block text-sm font-medium text-[#111827] mb-1">
            Password
          </label>
          <input
            id="password"
            type="password"
            aria-describedby={error ? "auth-error" : undefined}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder={mode === "register" ? `Minimum ${MIN_REGISTER_PASSWORD} characters` : "Your password"}
            className="w-full px-3 py-2.5 border border-[#E5E7EB] rounded text-sm min-h-[44px]"
          />
        </div>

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
          {loading ? "Please wait (the server may be waking up)..." : mode === "register" ? "Create Citizen Account" : "Sign in"}
        </button>
        {mode === "login" && (
          <p className="text-center text-sm">
            <a href="/reset-password" className="text-[#0F4C4C] underline">Forgot your password?</a>
          </p>
        )}
      </form>
    </div>
  );
}
