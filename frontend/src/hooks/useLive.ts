import { useEffect, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { api } from "../services/api";
import { saveSnapshot, loadSnapshot } from "../services/offline";
import type { Ball, Match, Chat } from "../types";
export function useLive(id = "demo") {
  const [match, setMatch] = useState<Match | null>(null),
    [balls, setBalls] = useState<Ball[]>([]),
    [connection, setConnection] = useState("Connecting"),
    [updated, setUpdated] = useState(""),
    [error, setError] = useState("");
  const query = useQueryClient();
  useEffect(() => {
    let cancelled = false,
      socket: WebSocket | undefined,
      timer: ReturnType<typeof setTimeout>,
      attempt = 0,
      current: Match | null = null,
      history: Ball[] = [],
      last = 0;
    const seen = new Set<number>();
    let chain = Promise.resolve();
    const publish = async () => {
      if (!current || cancelled) return;
      const at = new Date().toISOString();
      await saveSnapshot(current, history.slice(-500));
      if (cancelled) return;
      setMatch({ ...current });
      setBalls([...history].reverse());
      setUpdated(at);
    };
    const process = async (b: Ball) => {
      if (b.seq <= last) return;
      if (b.seq !== last + 1) throw new Error("Stream sequence gap");
      current = {
        ...(current || {
          id,
          name: "India vs Australia",
          status: "LIVE",
          aiAvailable: false,
        }),
        seq: b.seq,
        state: b.state,
        score: b.score,
      } as Match;
      history = [...history, b].slice(-500);
      await publish();
      last = b.seq;
    };
    const consume = async (b: Ball) => {
      if (b.seq <= last) return;
      if (b.seq > last + 1) {
        const r = await api.get(`/api/matches/${id}/balls?since=${last}`);
        for (const item of r.data.balls as Ball[]) await process(item);
      }
      await process(b);
    };
    const connect = () => {
      if (cancelled) return;
      if (!navigator.onLine) {
        setConnection("Offline");
        return;
      }
      setConnection(attempt ? "Reconnecting" : "Connecting");
      const base =
        import.meta.env.VITE_WS_BASE_URL ||
        `${location.protocol === "https:" ? "wss" : "ws"}://${location.host}`;
      socket = new WebSocket(`${base}/ws?matchId=${id}&since=${last}`);
      socket.onopen = () => {
        attempt = 0;
        setConnection("Live");
        setError("");
      };
      socket.onmessage = (e) => {
        chain = chain
          .then(async () => {
            const event = JSON.parse(e.data);
            if (event.eventId) {
              if (seen.has(event.eventId)) return;
              seen.add(event.eventId);
              if (seen.size > 4096) seen.delete(seen.values().next().value!);
            }
            if (event.type === "ball") await consume(event);
            else if (event.type === "commentary") {
              history = history.map((b) =>
                b.seq === event.seq
                  ? {
                      ...b,
                      commentary: event.commentary,
                      commentaryStatus: event.commentaryStatus,
                    }
                  : b,
              );
              await publish();
            } else if (event.type === "chat")
              query.setQueryData<Chat[]>(["chat", id], (old) => [
                event,
                ...(old || []).filter((x) => x.id !== event.id),
              ]);
            else if (event.type === "leaderboard")
              query.setQueryData(["leaderboard", id], event.entries);
            else if (event.type === "innings_summary")
              query.invalidateQueries({ queryKey: ["summaries"] });
            else if (
              event.type === "prediction_result" ||
              event.type === "prediction_locked"
            )
              query.invalidateQueries({ queryKey: ["predictions"] });
            else if (event.type === "heartbeat") socket?.send("pong");
          })
          .catch(() => {
            socket?.close();
            setConnection("Reconnecting");
          });
      };
      socket.onclose = () => {
        if (cancelled) return;
        setConnection(navigator.onLine ? "Reconnecting" : "Offline");
        timer = setTimeout(
          connect,
          Math.min(30000, 1000 * 2 ** attempt++) + Math.random() * 500,
        );
      };
      socket.onerror = () => socket?.close();
    };
    const start = async () => {
      try {
        const cache = await loadSnapshot(id);
        if (cache && !cancelled) {
          current = cache.match;
          history = cache.balls;
          last = current.seq;
          setMatch(current);
          setBalls([...history].reverse());
          setUpdated(cache.at);
        }
        if (!current) {
          const r = await api.get(`/api/matches/${id}`);
          current = r.data;
          last = current!.seq;
          const all = await api.get(
            `/api/matches/${id}/balls?since=${Math.max(0, last - 200)}`,
          );
          history = (all.data.balls as Ball[])
            .filter((b) => b.seq <= last)
            .slice(-500);
          await publish();
        } else {
          try {
            const r = await api.get(`/api/matches/${id}`);
            current!.aiAvailable = r.data.aiAvailable;
          } catch {}
        }
        connect();
      } catch {
        if (!cancelled) {
          setError("The match server is unavailable. Retrying automatically.");
          setConnection("Reconnecting");
          timer = setTimeout(start, 5000);
        }
      }
    };
    const online = () => {
        clearTimeout(timer);
        if (!socket || socket.readyState > 1) connect();
      },
      offline = () => {
        setConnection("Offline");
        socket?.close();
      };
    window.addEventListener("online", online);
    window.addEventListener("offline", offline);
    start();
    return () => {
      cancelled = true;
      clearTimeout(timer);
      socket?.close();
      window.removeEventListener("online", online);
      window.removeEventListener("offline", offline);
    };
  }, [id, query]);
  return { match, balls, connection, updated, error };
}
