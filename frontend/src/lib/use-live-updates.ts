"use client";

import { useEffect, useRef } from "react";

const API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "";
const USE_MOCK = process.env.NODE_ENV !== "production" && process.env.NEXT_PUBLIC_USE_MOCK === "true";
const POLL_MS = 90_000;

/**
 * Calls onUpdate when the backend pushes "complaint-updated", once on every (re)connect so nothing is missed
 * while offline, and every 90 s as a fallback. Reconnects with exponential backoff (1 s up to 30 s); when the
 * stream dies it checks the session and sends a signed-out user to /login.
 */
export function useLiveUpdates(onUpdate: () => void) {
  const latest = useRef(onUpdate);
  useEffect(() => {
    latest.current = onUpdate;
  });

  useEffect(() => {
    if (!API_BASE_URL || USE_MOCK) return;
    let es: EventSource | null = null;
    let retryTimer: ReturnType<typeof setTimeout> | undefined;
    let delay = 1000;
    let stopped = false;

    async function sessionExpired(): Promise<boolean> {
      try {
        const res = await fetch(`${API_BASE_URL}/api/v1/complaints/mine`, { credentials: "include" });
        return res.status === 401;
      } catch {
        return false; // offline: keep retrying
      }
    }

    function connect() {
      es = new EventSource(`${API_BASE_URL}/api/v1/events`, { withCredentials: true });
      es.onopen = () => {
        delay = 1000;
        latest.current();
      };
      es.addEventListener("complaint-updated", () => latest.current());
      es.onerror = () => {
        es?.close();
        es = null;
        void sessionExpired().then((expired) => {
          if (stopped) return;
          if (expired) {
            window.location.assign("/login?expired=1");
            return;
          }
          retryTimer = setTimeout(connect, delay);
          delay = Math.min(delay * 2, 30_000);
        });
      };
    }

    connect();
    const poll = setInterval(() => latest.current(), POLL_MS);
    return () => {
      stopped = true;
      es?.close();
      clearTimeout(retryTimer);
      clearInterval(poll);
    };
  }, []);
}
