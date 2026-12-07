"use client";

import { useCallback, useEffect, useRef, useState } from "react";

/** A short message that disappears by itself; announced politely to screen readers. */
export function useToast() {
  const [message, setMessage] = useState<string | null>(null);
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const show = useCallback((text: string) => {
    setMessage(text);
    if (timer.current) clearTimeout(timer.current);
    timer.current = setTimeout(() => setMessage(null), 6000);
  }, []);
  useEffect(() => () => { if (timer.current) clearTimeout(timer.current); }, []);
  return { message, show };
}

export function Toast({ message }: { message: string | null }) {
  return (
    <div role="status" aria-live="polite" className="fixed bottom-4 right-4 z-50 max-w-sm">
      {message && <div className="bg-[#111827] text-white text-sm px-4 py-3 rounded shadow">{message}</div>}
    </div>
  );
}
