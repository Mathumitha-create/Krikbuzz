import { useQuery } from "@tanstack/react-query";
import { Sparkles } from "lucide-react";
import { api } from "../services/api";
export default function Summaries({ cycle }: { cycle: string }) {
  const { data = [] } = useQuery<
    { innings: number; highlights: string[]; source: string }[]
  >({
    queryKey: ["summaries", cycle],
    queryFn: async () => (await api.get("/api/matches/demo/summaries")).data,
  });
  return (
    <>
      {data.map((s) => (
        <section className="panel summary" key={s.innings}>
          <h3>
            <Sparkles size={18} className="green" /> Innings {s.innings} · The
            key moments
          </h3>
          <ul>
            {s.highlights.map((h) => (
              <li key={h}>{h}</li>
            ))}
          </ul>
          <small className="subtle">
            {s.source === "AI"
              ? "AI selected highlights · Verified facts"
              : "Verified statistical highlights"}
          </small>
        </section>
      ))}
    </>
  );
}
