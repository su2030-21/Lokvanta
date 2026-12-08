import { MOCK_ANALYTICS, MOCK_COMPLAINTS, type ComplaintStatus } from "./mock-data";
import type {
  AcceptResolutionRequest,
  ActionResult,
  AnalyticsSummary,
  AuthResponse,
  ComplaintItem,
  LoginRequest,
  MlSuggestionResponse,
  RegisterRequest,
  SubmitComplaintRequest,
  UpdateStatusRequest,
} from "./types";

const API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "";
const USE_MOCK = process.env.NODE_ENV !== "production" && process.env.NEXT_PUBLIC_USE_MOCK === "true";

export class ApiClientError extends Error {
  status: number;
  retryAfter?: string;

  constructor(message: string, status: number, retryAfter?: string) {
    super(message);
    this.name = "ApiClientError";
    this.status = status;
    this.retryAfter = retryAfter;
  }
}

// The CSRF token lives in the server session: fetch once, reuse, refresh on 403 or after login/logout (new session).
let csrfToken: string | null = null;

async function getCsrfToken(force = false): Promise<string> {
  if (csrfToken && !force) return csrfToken;
  let res: Response;
  try {
    res = await fetch(`${API_BASE_URL}/api/v1/auth/csrf`, { credentials: "include" });
  } catch {
    throw new ApiClientError("Cannot reach the server. Check your connection and try again.", 0);
  }
  const body = res.ok ? ((await res.json()) as { token?: string }) : null;
  if (!body?.token) {
    throw new ApiClientError("Could not start a secure session. Please refresh the page and try again.", res.status);
  }
  csrfToken = body.token;
  return csrfToken;
}

/** Wakes a sleeping backend and fetches the CSRF token ahead of time so sign-in does not wait for it. Errors are ignored. */
export function warmUpApi(): void {
  if (API_BASE_URL) getCsrfToken().catch(() => undefined);
}

interface RequestOptions {
  /** Redirect to /login on 401. Turn off for optional background calls (e.g. ML suggestion). Default true. */
  redirectOn401?: boolean;
}

async function request<T>(
  path: string,
  init?: RequestInit,
  opts: RequestOptions = {},
  retried = false
): Promise<T> {
  if (!API_BASE_URL) {
    throw new ApiClientError("The service is not configured. Please try again later.", 500);
  }

  const method = (init?.method ?? "GET").toUpperCase();
  const mutating = method !== "GET" && method !== "HEAD";
  const xsrf = mutating ? await getCsrfToken(retried) : null;

  let res: Response;
  try {
    res = await fetch(`${API_BASE_URL}${path}`, {
      ...init,
      credentials: "include",
      headers: {
        "Content-Type": "application/json",
        ...(xsrf ? { "X-XSRF-TOKEN": xsrf } : {}),
        ...(init?.headers ?? {}),
      },
    });
  } catch {
    throw new ApiClientError("Cannot reach the server. Check your connection and try again.", 0);
  }

  // A stale CSRF token (new session after login, or expired) looks like a 403: refresh it and retry once.
  if (res.status === 403 && mutating && !retried) {
    return request<T>(path, init, opts, true);
  }

  if (!res.ok) {
    const retryAfter = res.headers.get("Retry-After") ?? undefined;
    let message = `Request failed (${res.status})`;
    try {
      const body = (await res.json()) as { message?: string };
      if (body?.message) message = body.message;
    } catch {
      // keep default message
    }
    if (res.status === 403) message = "You are not permitted to do that.";
    if (res.status === 429 && retryAfter) message = `Too many requests. Please try again in ${retryAfter} seconds.`;
    if (
      res.status === 401 &&
      opts.redirectOn401 !== false &&
      !path.startsWith("/api/v1/auth/login") &&
      typeof window !== "undefined" &&
      !window.location.pathname.startsWith("/login")
    ) {
      window.location.assign("/login?expired=1");
    }
    throw new ApiClientError(message, res.status, retryAfter);
  }

  if (path.startsWith("/api/v1/auth/login") || path.startsWith("/api/v1/auth/logout")) csrfToken = null;
  if (res.status === 204) return undefined as T;
  return (await res.json()) as T;
}

const STATUSES: readonly ComplaintStatus[] = [
  "SUBMITTED", "ASSIGNED", "IN_PROGRESS", "AWAITING_INFORMATION", "RESOLUTION_PROPOSED", "RESOLVED", "REOPENED",
];
const PRIORITIES: readonly ComplaintItem["priority"][] = ["URGENT", "HIGH", "NORMAL", "LOW"];

/** Runtime check: an unexpected value from the server falls back instead of crashing a lookup table. */
function oneOf<T extends string>(value: unknown, allowed: readonly T[], fallback: T): T {
  return allowed.includes(value as T) ? (value as T) : fallback;
}

function mapAction(raw: Record<string, unknown>): ActionResult {
  return {
    referenceId: String(raw.referenceId ?? ""),
    status: oneOf(raw.status, STATUSES, "SUBMITTED"),
    rating: raw.rating == null ? undefined : Number(raw.rating),
  };
}

function mapComplaint(raw: Record<string, unknown>): ComplaintItem {
  const timelineRaw = Array.isArray(raw.timeline) ? raw.timeline : [];
  return {
    referenceId: String(raw.reference_id ?? raw.referenceId ?? ""),
    title: String(raw.title ?? ""),
    category: String(raw.category ?? raw.department ?? ""),
    department: String(raw.department ?? ""),
    zone: String(raw.zone ?? ""),
    ward: String(raw.ward ?? ""),
    description: String(raw.description ?? ""),
    status: oneOf(raw.status, STATUSES, "SUBMITTED"),
    priority: oneOf(raw.priority, PRIORITIES, "NORMAL"),
    submittedAt: String(raw.created_at ?? raw.submittedAt ?? ""),
    slaDueAt: String(raw.sla_due_at ?? raw.slaDueAt ?? ""),
    escalationLevel: Number(raw.escalation_level ?? raw.escalationLevel ?? 0) as 0 | 1 | 2,
    rating: raw.rating == null ? undefined : Number(raw.rating),
    timeline: timelineRaw.map((ev: Record<string, unknown>, idx: number) => ({
      id: String(ev.id ?? idx),
      timestamp: String(ev.created_at ?? ev.timestamp ?? ""),
      actor: String(ev.actor ?? ""),
      action: String(ev.action ?? ""),
      note: String(ev.note ?? ""),
    })),
  };
}

// 1. Auth Endpoints
export async function registerCitizen(payload: RegisterRequest): Promise<AuthResponse> {
  if (USE_MOCK) {
    return { userId: "u_mock_101", name: payload.name, role: "CITIZEN" };
  }
  return request<AuthResponse>("/api/v1/auth/register", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

/** forgot-password, reset-password and verify-email: small POSTs that return {ok:true}. */
export async function authAction(action: "forgot-password" | "reset-password" | "verify-email", body: Record<string, string>): Promise<void> {
  if (USE_MOCK) return;
  await request<{ ok: boolean }>(`/api/v1/auth/${action}`, { method: "POST", body: JSON.stringify(body) }, { redirectOn401: false });
}

export async function loginWithEmail(payload: LoginRequest): Promise<AuthResponse> {
  if (USE_MOCK) {
    return { userId: "u_mock_101", name: "Ananya Deshmukh", role: "CITIZEN" };
  }
  return request<AuthResponse>("/api/v1/auth/login", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

// 2. Public Tracking Endpoint
export async function trackComplaint(referenceId: string): Promise<ComplaintItem | null> {
  if (USE_MOCK) {
    return (
      MOCK_COMPLAINTS.find(
        (c) => c.referenceId.toLowerCase() === referenceId.trim().toLowerCase()
      ) ?? null
    );
  }
  try {
    const data = await request<Record<string, unknown>>(
      `/api/v1/public/track/${encodeURIComponent(referenceId.trim())}`
    );
    return mapComplaint(data);
  } catch (err) {
    if (err instanceof ApiClientError && err.status === 404) {
      return null;
    }
    throw err;
  }
}

// 3. Citizen Complaint Endpoints
export async function submitComplaint(
  payload: SubmitComplaintRequest,
  idempotencyKey: string
): Promise<ComplaintItem> {
  if (USE_MOCK) {
    return {
      ...MOCK_COMPLAINTS[0],
      referenceId: "LKV-2026-RDS-000199",
      title: payload.title,
      zone: payload.zone,
      ward: payload.ward,
      description: payload.description,
      status: "ASSIGNED",
    };
  }
  const data = await request<Record<string, unknown>>("/api/v1/complaints", {
    method: "POST",
    headers: { "Idempotency-Key": idempotencyKey },
    body: JSON.stringify(payload),
  });
  return mapComplaint(data);
}

export async function getMyComplaints(): Promise<ComplaintItem[]> {
  if (USE_MOCK) return MOCK_COMPLAINTS;
  const rows = await request<Record<string, unknown>[]>("/api/v1/complaints/mine");
  return rows.map(mapComplaint);
}

export async function acceptResolution(
  referenceId: string,
  payload: AcceptResolutionRequest
): Promise<ActionResult> {
  if (USE_MOCK) return { referenceId, status: "RESOLVED", rating: payload.rating };
  const data = await request<Record<string, unknown>>(
    `/api/v1/complaints/${encodeURIComponent(referenceId)}/accept`,
    {
      method: "POST",
      body: JSON.stringify(payload),
    }
  );
  return mapAction(data);
}

export async function reopenComplaint(referenceId: string, reason: string): Promise<ActionResult> {
  if (USE_MOCK) return { referenceId, status: "REOPENED" };
  const data = await request<Record<string, unknown>>(
    `/api/v1/complaints/${encodeURIComponent(referenceId)}/reopen`,
    {
      method: "POST",
      body: JSON.stringify({ reason }),
    }
  );
  return mapAction(data);
}

// 4. Staff Endpoints
export async function getStaffQueue(): Promise<ComplaintItem[]> {
  if (USE_MOCK) return MOCK_COMPLAINTS;
  const rows = await request<Record<string, unknown>[]>("/api/v1/staff/complaints");
  return rows.map(mapComplaint);
}

export async function updateComplaintStatus(
  referenceId: string,
  payload: UpdateStatusRequest
): Promise<ActionResult> {
  if (USE_MOCK) return { referenceId, status: payload.status };
  const data = await request<Record<string, unknown>>(
    `/api/v1/staff/complaints/${encodeURIComponent(referenceId)}/status`,
    {
      method: "PATCH",
      body: JSON.stringify(payload),
    }
  );
  return mapAction(data);
}

// 5. Analytics & Assistive ML Endpoints
export async function getAnalyticsSummary(): Promise<AnalyticsSummary> {
  if (USE_MOCK) {
    return {
      totalComplaints: 1230890,
      resolvedComplaints: 1118036,
      withinSlaCount: 1088000,
      escalatedCount: 137850,
      avgSatisfaction: 4.4,
      byDepartment: MOCK_ANALYTICS.zoneBreakdown.map((z) => ({
        department: z.zone,
        total: z.total,
        closed: Math.round((z.total * parseFloat(z.closedPct)) / 100),
      })),
    };
  }
  return request<AnalyticsSummary>("/api/v1/public/analytics/summary");
}

export async function predictDepartment(text: string): Promise<MlSuggestionResponse> {
  if (USE_MOCK) {
    return { department: "Electrical", confidence: 0.89 };
  }
  return request<MlSuggestionResponse>(
    "/api/v1/complaints/suggest-department",
    { method: "POST", body: JSON.stringify({ text }) },
    { redirectOn401: false } // optional hint: never kick a logged-out user off the form
  );
}

export interface ChatSource {
  id: number;
  title: string;
  url: string | null;
  language: "en" | "kn";
  reviewStatus: string;
  lastVerified: string | null;
}
export interface ChatReply {
  reply: string;
  language: "en" | "kn";
  grounded: boolean;
  sources: ChatSource[];
}

export async function sendChatMessage(message: string, language: "en" | "kn" | "auto"): Promise<ChatReply> {
  return request<ChatReply>(
    "/api/v1/chat/messages",
    { method: "POST", body: JSON.stringify({ message, language }) },
    { redirectOn401: false }
  );
}
