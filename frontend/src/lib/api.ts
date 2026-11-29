import { MOCK_ANALYTICS, MOCK_COMPLAINTS } from "./mock-data";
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
const USE_MOCK = process.env.NEXT_PUBLIC_USE_MOCK !== "false";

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

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  if (!API_BASE_URL) {
    throw new ApiClientError(
      "NEXT_PUBLIC_API_BASE_URL is not configured in frontend/.env.local.",
      500
    );
  }

  const res = await fetch(`${API_BASE_URL}${path}`, {
    ...init,
    credentials: "include",
    headers: {
      "Content-Type": "application/json",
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
  return request<ComplaintItem>(`/api/v1/public/track/${encodeURIComponent(referenceId.trim())}`);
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
  return request<ComplaintItem>("/api/v1/complaints", {
    method: "POST",
    headers: { "Idempotency-Key": idempotencyKey },
    body: JSON.stringify(payload),
  });
}

export async function getMyComplaints(): Promise<ComplaintItem[]> {
  if (USE_MOCK) return MOCK_COMPLAINTS;
  return request<ComplaintItem[]>("/api/v1/complaints/mine");
}

export async function acceptResolution(
  referenceId: string,
  payload: AcceptResolutionRequest
): Promise<ComplaintItem> {
  if (USE_MOCK) {
    const found = MOCK_COMPLAINTS.find((c) => c.referenceId === referenceId) ?? MOCK_COMPLAINTS[0];
    return { ...found, status: "RESOLVED", rating: payload.rating };
  }
  return request<ComplaintItem>(`/api/v1/complaints/${encodeURIComponent(referenceId)}/accept`, {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export async function reopenComplaint(referenceId: string, reason: string): Promise<ComplaintItem> {
  if (USE_MOCK) {
    const found = MOCK_COMPLAINTS.find((c) => c.referenceId === referenceId) ?? MOCK_COMPLAINTS[0];
    return { ...found, status: "REOPENED" };
  }
  return request<ComplaintItem>(`/api/v1/complaints/${encodeURIComponent(referenceId)}/reopen`, {
    method: "POST",
    body: JSON.stringify({ reason }),
  });
}

// 4. Staff Endpoints
export async function getStaffQueue(): Promise<ComplaintItem[]> {
  if (USE_MOCK) return MOCK_COMPLAINTS;
  return request<ComplaintItem[]>("/api/v1/staff/complaints");
}

export async function updateComplaintStatus(
  referenceId: string,
  payload: UpdateStatusRequest
): Promise<ComplaintItem> {
  if (USE_MOCK) {
    const found = MOCK_COMPLAINTS.find((c) => c.referenceId === referenceId) ?? MOCK_COMPLAINTS[0];
    return { ...found, status: payload.status };
  }
  return request<ComplaintItem>(`/api/v1/staff/complaints/${encodeURIComponent(referenceId)}/status`, {
    method: "PATCH",
    body: JSON.stringify(payload),
  });
}

// 5. Analytics & Assistive ML Endpoints
export async function getAnalyticsSummary(): Promise<AnalyticsSummary> {
  if (USE_MOCK) return MOCK_ANALYTICS;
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
