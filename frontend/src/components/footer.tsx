import Link from "next/link";

export function Footer() {
  return (
    <footer className="border-t border-[#E5E7EB] bg-white mt-12">
      <div className="max-w-6xl mx-auto px-4 sm:px-6 py-6 flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 text-xs text-[#4B5563]">
        <div>
          <p className="font-semibold text-[#111827]">Lokvanta — Digital Complaint &amp; Grievance Management</p>
          <p className="mt-1">Frontend Skeleton (Mock Data Mode · Not yet connected to Spring Boot backend)</p>
        </div>
        <div className="flex flex-wrap gap-4">
          <Link href="/track" className="hover:underline text-[#A8481F]">Track Complaint</Link>
          <Link href="/analytics" className="hover:underline text-[#A8481F]">BBMP &amp; Live Analytics</Link>
          <Link href="/login" className="hover:underline text-[#A8481F]">DPDP Privacy &amp; Sign In</Link>
        </div>
      </div>
    </footer>
  );
}
