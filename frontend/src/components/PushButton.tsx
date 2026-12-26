import { useState } from "react";
import { Bell } from "lucide-react";
import { api, message } from "../services/api";
import { useAuth } from "../stores/auth";
export default function PushButton() {
  const user = useAuth((s) => s.user),
    [status, setStatus] = useState(""),
    [busy, setBusy] = useState(false);
  const supported =
    "serviceWorker" in navigator &&
    "PushManager" in window &&
    "Notification" in window;
  async function subscribe() {
    if (!user) {
      setStatus("Sign in to subscribe to wicket alerts.");
      return;
    }
    setBusy(true);
    try {
      const { data } = await api.get("/api/push/config");
      if (!data.available) {
        setStatus("Wicket alerts need server VAPID configuration.");
        return;
      }
      if ((await Notification.requestPermission()) !== "granted") {
        setStatus("Notification permission was not granted.");
        return;
      }
      const registration = await navigator.serviceWorker.ready;
      const raw = atob(data.publicKey.replace(/-/g, "+").replace(/_/g, "/"));
      const key = Uint8Array.from(raw, (c) => c.charCodeAt(0));
      let subscription = await registration.pushManager.getSubscription();
      if (!subscription)
        subscription = await registration.pushManager.subscribe({
          userVisibleOnly: true,
          applicationServerKey: key,
        });
      await api.post(
        "/api/matches/demo/push-subscriptions",
        subscription.toJSON(),
      );
      setStatus("Wicket alerts enabled.");
    } catch (e) {
      setStatus(message(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className="push-control">
      <button
        className="text-link"
        onClick={subscribe}
        disabled={busy || !supported}
      >
        <Bell size={14} />
        {busy ? "Subscribing…" : "Wicket alerts"}
      </button>
      {status && (
        <p role="status" className="subtle">
          {status}
        </p>
      )}
      {!supported && (
        <small className="subtle">
          Push notifications are unavailable in this browser.
        </small>
      )}
    </div>
  );
}
