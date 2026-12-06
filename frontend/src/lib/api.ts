import { MOCK_ANALYTICS, MOCK_COMPLAINTS, type ComplaintStatus } from "./mock-data";
import type {
  AcceptResolutionRequest,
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
const USE_MOCK = process.env.NEXT_PUBLIC_USE_MOCK === "true";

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

function getXsrfToken(): string | null {
  if (typeof document === "undefined") return null;
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
  return match ? decodeURIComponent(match[1]) : null;
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  if (!API_BASE_URL) {
    throw new ApiClientError(
      "NEXT_PUBLIC_API_BASE_URL is not configured in frontend/.env.local.",
      500
    );
  }

  const method = (init?.method ?? "GET").toUpperCase();
  let xsrf = method !== "GET" && method !== "HEAD" ? getXsrfToken() : null;
  if (method !== "GET" && method !== "HEAD" && typeof window !== "undefined") {
    try {
      const csrfRes = await fetch(`${API_BASE_URL}/api/v1/auth/csrf`, { credentials: "include" });
      if (csrfRes.ok) {
        const csrfBody = (await csrfRes.json()) as { token?: string };
        xsrf = csrfBody.token ?? getXsrfToken();
      }
    } catch {
      // fall back to cookie
    }
  }

  const res = await fetch(`${API_BASE_URL}${path}`, {
    ...init,
    credentials: "include",
    headers: {
      "Content-Type": "application/json",
      ...(xsrf ? { "X-XSRF-TOKEN": xsrf } : {}),
      ...(init?.headers ?? {}),
    },
  });

  if (!res.ok) {
    let message = `Request failed (${res.status})`;
    try {
      const body = (await res.json()) as { message?: string };
      if (body?.message) message = body.message;
    } catch {
      // keep default message
    }
    throw new ApiClientError(message, res.status, res.headers.get("Retry-After") ?? undefined);
  }

  return (await res.json()) as T;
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
    status: String(raw.status ?? "SUBMITTED") as ComplaintStatus,
    priority: (String(raw.priority ?? "NORMAL") as ComplaintItem["priority"]),
    assignedOfficer: String(raw.assignedOfficer ?? "Assigned Officer"),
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
    return { userId: "u_mock_101", name: payload.name, role: "CITIZEN", verificationRequired: true };
  }
  return request<AuthResponse>("/api/v1/auth/register", {
    method: "POST",
    body: JSON.stringify(payload),
  });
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

export async function sendPhoneOtp(phone: string): Promise<{ sent: boolean }> {
  if (USE_MOCK) {
    return { sent: phone.trim().length >= 10 };
  }
  return request<{ sent: boolean }>("/api/v1/auth/otp/send", {
    method: "POST",
    body: JSON.stringify({ phone }),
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
): Promise<ComplaintItem> {
  if (USE_MOCK) {
    const found = MOCK_COMPLAINTS.find((c) => c.referenceId === referenceId) ?? MOCK_COMPLAINTS[0];
    return { ...found, status: "RESOLVED", rating: payload.rating };
  }
  const data = await request<Record<string, unknown>>(
    `/api/v1/complaints/${encodeURIComponent(referenceId)}/accept`,
    {
      method: "POST",
      body: JSON.stringify(payload),
    }
  );
  return mapComplaint(data);
}

export async function reopenComplaint(referenceId: string, reason: string): Promise<ComplaintItem> {
  if (USE_MOCK) {
    const found = MOCK_COMPLAINTS.find((c) => c.referenceId === referenceId) ?? MOCK_COMPLAINTS[0];
    return { ...found, status: "REOPENED" };
  }
  const data = await request<Record<string, unknown>>(
    `/api/v1/complaints/${encodeURIComponent(referenceId)}/reopen`,
    {
      method: "POST",
      body: JSON.stringify({ reason }),
    }
  );
  return mapComplaint(data);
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
): Promise<ComplaintItem> {
  if (USE_MOCK) {
    const found = MOCK_COMPLAINTS.find((c) => c.referenceId === referenceId) ?? MOCK_COMPLAINTS[0];
    return { ...found, status: payload.status };
  }
  const data = await request<Record<string, unknown>>(
    `/api/v1/staff/complaints/${encodeURIComponent(referenceId)}/status`,
    {
      method: "PATCH",
      body: JSON.stringify(payload),
    }
  );
  return mapComplaint(data);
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
  return request<MlSuggestionResponse>("/api/v1/complaints/suggest-department", {
    method: "POST",
    body: JSON.stringify({ text }),
  });
}
