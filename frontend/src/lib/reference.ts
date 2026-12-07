// Static reference data shared by the pages. Category ids MUST equal categories.code in the backend (V1__core_schema.sql).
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
