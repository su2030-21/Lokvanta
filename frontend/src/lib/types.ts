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
  categoryCode: string;
  zone: string;
  ward: string;
  title: string;
  description: string;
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
}

export type ComplaintItem = Complaint;
