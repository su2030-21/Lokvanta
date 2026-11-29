export type ComplaintStatus =
  | "SUBMITTED"
  | "ASSIGNED"
  | "IN_PROGRESS"
  | "AWAITING_INFORMATION"
  | "RESOLUTION_PROPOSED"
  | "RESOLVED"
  | "REOPENED";

export interface TimelineEvent {
  id: string;
  timestamp: string;
  actor: string;
  action: string;
  note: string;
}

export interface Complaint {
  referenceId: string;
  title: string;
  category: string;
  department: string;
  zone: string;
  ward: string;
  description: string;
  status: ComplaintStatus;
  priority: "URGENT" | "HIGH" | "NORMAL" | "LOW";
  assignedOfficer: string;
  submittedAt: string;
  slaDueAt: string;
  escalationLevel: 0 | 1 | 2;
  rating?: number;
  timeline: TimelineEvent[];
}

export const BBMP_CATEGORIES = [
  { id: "electrical", name: "Electrical", dept: "Streetlights & Electrical Dept", slaHours: 72 },
  { id: "swm", name: "Solid Waste (Garbage) Related", dept: "Solid Waste Management (SWM)", slaHours: 48 },
  { id: "roads", name: "Road Maintenance (Engg)", dept: "Roads & Infrastructure", slaHours: 72 },
  { id: "forest", name: "Forest & Fallen Trees", dept: "Urban Forestry", slaHours: 24 },
  { id: "veterinary", name: "Veterinary & Animal Control", dept: "Animal Husbandry & Vet", slaHours: 120 },
  { id: "health", name: "Health Dept & Sanitation", dept: "Public Health", slaHours: 72 },
  { id: "khata", name: "E-Khata / Khata Services", dept: "Revenue & Khata", slaHours: 240 },
  { id: "swd", name: "Storm Water Drain (SWD)", dept: "Storm Water Drains", slaHours: 48 },
];

export const BBMP_ZONES = [
  "East",
  "South",
  "Mahadevapura",
  "Bommanahalli",
  "RRNagar",
  "West",
  "Yelahanka",
  "Dasarahalli",
];

export const SLA_TABLE = [
  { priority: "URGENT", examples: "Live electric wire, fallen tree blocking road, flooding", sla: "24 business hrs" },
  { priority: "HIGH", examples: "Waterlogged pothole, streetlight outage on main road", sla: "72 business hrs" },
  { priority: "NORMAL", examples: "Missed garbage pickup, blocked side drain", sla: "120 business hrs" },
  { priority: "LOW", examples: "E-Khata correction, routine park maintenance", sla: "240 business hrs" },
];

export const MOCK_COMPLAINTS: Complaint[] = [
  {
    referenceId: "LKV-2026-RDS-000142",
    title: "Deep waterlogged pothole near Metro Pillar 48",
    category: "Road Maintenance (Engg)",
    department: "Roads & Infrastructure",
    zone: "East",
    ward: "Ward 111 - Shantala Nagar",
    description: "Large pothole on MG Road eastbound lane causing two-wheeler skids during evening traffic.",
    status: "IN_PROGRESS",
    priority: "HIGH",
    assignedOfficer: "Rajesh Kulkarni (Junior Engineer)",
    submittedAt: "2026-11-28 09:15 IST",
    slaDueAt: "2026-12-01 17:30 IST",
    escalationLevel: 0,
    timeline: [
      { id: "e1", timestamp: "2026-11-28 09:15 IST", actor: "Ananya Deshmukh (Citizen)", action: "SUBMITTED", note: "Complaint filed with 2 site photos." },
      { id: "e2", timestamp: "2026-11-28 09:16 IST", actor: "System Router", action: "ASSIGNED", note: "Assigned to Rajesh Kulkarni (Roads & Infrastructure)." },
      { id: "e3", timestamp: "2026-11-28 14:20 IST", actor: "Rajesh Kulkarni (Officer)", action: "IN_PROGRESS", note: "Field inspection completed; cold-mix asphalt crew scheduled." },
    ],
  },
  {
    referenceId: "LKV-2026-ELC-000089",
    title: "Four consecutive streetlights dark on 12th Main",
    category: "Electrical",
    department: "Streetlights & Electrical Dept",
    zone: "South",
    ward: "Ward 151 - Koramangala",
    description: "LED poles 14 through 17 have been off since Tuesday night near the bus stop.",
    status: "RESOLUTION_PROPOSED",
    priority: "HIGH",
    assignedOfficer: "Kavitha Rao (Assistant Engineer)",
    submittedAt: "2026-11-26 19:40 IST",
    slaDueAt: "2026-11-29 19:40 IST",
    escalationLevel: 0,
    timeline: [
      { id: "e4", timestamp: "2026-11-26 19:40 IST", actor: "Vikram Menon (Citizen)", action: "SUBMITTED", note: "Filed via web portal." },
      { id: "e5", timestamp: "2026-11-27 10:05 IST", actor: "Kavitha Rao (Officer)", action: "IN_PROGRESS", note: "Feeder pillar fuse fault identified." },
      { id: "e6", timestamp: "2026-11-28 18:10 IST", actor: "Kavitha Rao (Officer)", action: "RESOLUTION_PROPOSED", note: "Feeder timer replaced and all 4 lamps tested. Awaiting citizen confirmation." },
    ],
  },
  {
    referenceId: "LKV-2026-SWM-000215",
    title: "Overflowing community bin beside Primary School",
    category: "Solid Waste (Garbage) Related",
    department: "Solid Waste Management (SWM)",
    zone: "Mahadevapura",
    ward: "Ward 85 - Doddanekundi",
    description: "Waste collection van has skipped the lane for 3 days.",
    status: "AWAITING_INFORMATION",
    priority: "NORMAL",
    assignedOfficer: "Suresh Babu (Health Inspector)",
    submittedAt: "2026-11-27 08:30 IST",
    slaDueAt: "2026-12-02 08:30 IST",
    escalationLevel: 1,
    timeline: [
      { id: "e7", timestamp: "2026-11-27 08:30 IST", actor: "Meera Nair (Citizen)", action: "SUBMITTED", note: "Submitted complaint." },
      { id: "e8", timestamp: "2026-11-28 11:00 IST", actor: "Suresh Babu (Officer)", action: "AWAITING_INFORMATION", note: "Please confirm the cross-street number so the tipper auto can enter. (SLA clock paused)" },
    ],
  },
];

export const MOCK_ANALYTICS = {
  kpis: [
    { label: "Avg Resolution Time", value: "34.2 hrs", sub: "Target: < 48 business hrs" },
    { label: "Resolved Within SLA", value: "88.4%", sub: "Target: >= 85%" },
    { label: "Escalation Rate", value: "11.2%", sub: "Level 1 & Level 2 combined" },
    { label: "Citizen Satisfaction", value: "4.4 / 5", sub: "From verified closures" },
  ],
  zoneBreakdown: [
    { zone: "East", total: 205686, closedPct: "91.4%" },
    { zone: "South", total: 203421, closedPct: "90.8%" },
    { zone: "Mahadevapura", total: 188384, closedPct: "89.2%" },
    { zone: "Bommanahalli", total: 170358, closedPct: "88.7%" },
    { zone: "RRNagar", total: 156564, closedPct: "91.0%" },
    { zone: "West", total: 138897, closedPct: "92.1%" },
  ],
};
