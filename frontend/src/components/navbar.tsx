"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useState } from "react";
import { Menu, X, ShieldCheck } from "lucide-react";

const NAV_LINKS = [
  { href: "/track", label: "Track" },
  { href: "/chat", label: "Ask / ಕೇಳಿ" },
  { href: "/citizen", label: "Citizen" },
  { href: "/staff", label: "Staff" },
  { href: "/analytics", label: "Analytics" },
  { href: "/login", label: "Sign in" },
];

export function Navbar() {
  const pathname = usePathname();
  const [open, setOpen] = useState(false);

  return (
    <header className="bg-white border-b border-[#E5E7EB] sticky top-0 z-30">
      <div className="max-w-6xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between gap-4">
        <Link href="/" className="flex items-center gap-2 font-bold text-lg text-[#0F4C4C]">
          <ShieldCheck className="w-5 h-5 text-[#0F4C4C]" />
          <span>Lokvanta</span>
        </Link>

        {/* Desktop Nav */}
        <nav className="hidden md:flex items-center gap-1" aria-label="Main navigation">
          {NAV_LINKS.map((link) => {
            const active = pathname === link.href;
            return (
              <Link
                key={link.href}
                href={link.href}
                className={`px-3 py-2 text-sm font-medium rounded min-h-[44px] flex items-center transition-colors ${
                  active
                    ? "text-[#0F4C4C] bg-[#FAF9F6] border border-[#E5E7EB]"
                    : "text-[#4B5563] hover:text-[#111827]"
                }`}
              >
                {link.label}
              </Link>
            );
          })}
          <Link
            href="/submit"
            className="ml-2 px-4 py-2.5 text-sm font-semibold text-white bg-[#B5502B] hover:bg-[#9E4322] rounded min-h-[44px] flex items-center transition-colors"
          >
            File a complaint
          </Link>
        </nav>

        {/* Mobile Menu Toggle */}
        <button
          type="button"
          onClick={() => setOpen((v) => !v)}
          className="md:hidden p-2.5 min-h-[44px] min-w-[44px] flex items-center justify-center border border-[#E5E7EB] rounded text-[#111827]"
          aria-label={open ? "Close menu" : "Open menu"}
          aria-expanded={open}
        >
          {open ? <X className="w-5 h-5" /> : <Menu className="w-5 h-5" />}
        </button>
      </div>

      {/* Mobile Overlay Drawer */}
      {open && (
        <nav
          className="md:hidden fixed inset-x-0 top-16 bottom-0 z-50 border-t border-[#E5E7EB] bg-white px-4 py-4 space-y-1 overflow-y-auto"
          aria-label="Mobile navigation"
        >
          {NAV_LINKS.map((link) => (
            <Link
              key={link.href}
              href={link.href}
              onClick={() => setOpen(false)}
              className="flex items-center px-3 py-2.5 text-sm font-medium text-[#111827] hover:bg-[#FAF9F6] rounded min-h-[44px]"
            >
              {link.label}
            </Link>
          ))}
          <Link
            href="/submit"
            onClick={() => setOpen(false)}
            className="flex items-center justify-center mt-3 px-4 py-2.5 text-sm font-semibold text-white bg-[#B5502B] rounded min-h-[44px]"
          >
            File a complaint
          </Link>
        </nav>
      )}
    </header>
  );
}
