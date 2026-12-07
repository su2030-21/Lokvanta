/** Dates from the API are ISO instants; show them in Bengaluru time. Unparseable input is shown as-is. */
export function formatIst(value: string): string {
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? value : d.toLocaleString("en-IN", { timeZone: "Asia/Kolkata", dateStyle: "medium", timeStyle: "short" });
}
