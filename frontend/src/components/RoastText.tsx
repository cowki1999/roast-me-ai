"use client";
import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import type { Roast } from "@/lib/types";

/** The rival's line; re-checks visibility on focus so suppression shows through. */
export default function RoastText({ initial }: { initial: Roast }) {
  const query = useQuery({
    queryKey: ["roast", initial.id],
    queryFn: ({ signal }) => api<Roast>(`/roasts/${initial.id}`, { signal }),
    initialData: initial,
    refetchOnWindowFocus: true,
  });
  if (query.data.visibility === "SUPPRESSED") return null;
  return (
    <p className="quote" role="status">
      {query.data.text}
    </p>
  );
}
