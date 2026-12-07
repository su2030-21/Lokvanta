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
  /** Temporary credentials (bootstrap/admin-created/reset): the user must set a new password. */
  mustChangePassword?: boolean;
}

export interface SubmitComplaintRequest {
  categoryCode: string;
  zone: string;
  ward: string;
  title: string;
  description: string;
}

export interface UpdateStatusRequest {
  status: ComplaintStatus;
  /** Private note, never shown to the citizen. */
  remarks?: string;
  /** Message the citizen sees on the public timeline. */
  publicNote?: string;
}

export interface AcceptResolutionRequest {
  rating: number;
  feedback?: string;
}

export interface AnalyticsSummary {
  totalComplaints: number;
  resolvedComplaints: number;
  withinSlaCount: number;
  escalatedCount: number;
  avgSatisfaction: number;
  byDepartment: { department: string; total: number; closed: number }[];
}

export interface MlSuggestionResponse {
  department: string;
  confidence: number;
  /** Lokvanta category code; null when the model is unsure or the ML service is down. */
  categoryCode?: string | null;
}

export type ComplaintItem = Complaint;

/** What accept / reopen / status-change return: just the new state, not a full complaint. */
export interface ActionResult {
  referenceId: string;
  status: ComplaintStatus;
  rating?: number;
}
