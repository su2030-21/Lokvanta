import type { Complaint, ComplaintStatus } from "./mock-data";

export type UserRole = "CITIZEN" | "OFFICER" | "SUPERVISOR" | "ADMIN";

export interface RegisterRequest {
  name: string;
  email: string;
  phone?: string;
  password: string;
  dpdpConsent: boolean;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface AuthResponse {
  userId: string;
  name: string;
  role: UserRole;
  verificationRequired?: boolean;
}

export interface SubmitComplaintRequest {
  categoryId: string;
  zone: string;
  ward: string;
  title: string;
  description: string;
  attachmentName?: string | null;
}

export interface UpdateStatusRequest {
  status: ComplaintStatus;
  remarks?: string;
}

export interface AcceptResolutionRequest {
  rating: number;
  feedback?: string;
}

export interface AnalyticsSummary {
  kpis: { label: string; value: string; sub: string }[];
  zoneBreakdown: { zone: string; total: number; closedPct: string }[];
}

export interface MlSuggestionResponse {
  department: string;
  confidence: number;
}

export type ComplaintItem = Complaint;
