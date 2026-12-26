import { create } from "zustand";
import type { User } from "../types";
interface Auth {
  user: User | null;
  set: (token: string, user: User) => void;
  logout: () => void;
}
function saved() {
  try {
    return JSON.parse(sessionStorage.getItem("user") || "null");
  } catch {
    return null;
  }
}
export const useAuth = create<Auth>((set) => ({
  user: saved(),
  set: (token, user) => {
    sessionStorage.setItem("token", token);
    sessionStorage.setItem("user", JSON.stringify(user));
    set({ user });
  },
  logout: () => {
    sessionStorage.removeItem("token");
    sessionStorage.removeItem("user");
    set({ user: null });
  },
}));
