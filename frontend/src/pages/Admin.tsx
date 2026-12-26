import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Navigate } from "react-router-dom";
import { api, message } from "../services/api";
import { useAuth } from "../stores/auth";
export default function Admin() {
  const user = useAuth((s) => s.user),
    q = useQueryClient();
  const [error, setError] = useState("");
  const { data, isError } = useQuery<Record<string, unknown>>({
    queryKey: ["admin"],
    queryFn: async () => (await api.get("/api/admin/status")).data,
    enabled: user?.role === "ADMIN",
    refetchInterval: 5000,
  });
  if (user?.role !== "ADMIN") return <Navigate to="/login" replace />;
  async function action(path: string) {
    try {
      await api.post(path);
      q.invalidateQueries({ queryKey: ["admin"] });
    } catch (e) {
      setError(message(e));
    }
  }
  return (
    <main className="container admin">
      <span className="eyebrow green">OPERATIONS</span>
      <h1>Match control.</h1>
      {(isError || error) && (
        <p className="error">{error || "Unable to load backend status"}</p>
      )}
      <div className="admin-grid">
        {Object.entries(data || {})
          .filter(([k]) => k !== "match")
          .map(([k, v]) => (
            <div className="panel" key={k}>
              <span className="subtle">{k}</span>
              <h2>{String(v)}</h2>
            </div>
          ))}
      </div>
      <div className="panel">
        <h3>Authorized controls</h3>
        <div className="hero-actions">
          <button
            className="btn"
            onClick={() => action("/api/matches/demo/simulate")}
          >
            Generate delivery
          </button>
          <button
            className="btn secondary"
            onClick={() => action("/api/admin/ai/retry")}
          >
            Retry failed AI jobs
          </button>
        </div>
        <details>
          <summary>Inspect current simulator state</summary>
          <pre>{JSON.stringify(data?.match, null, 2)}</pre>
        </details>
      </div>
    </main>
  );
}
