import axios from "axios";
export const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || "",
  timeout: 15000,
});
api.interceptors.request.use((c) => {
  const t = sessionStorage.getItem("token");
  if (t && !c.url?.startsWith("/api/auth/")) c.headers.Authorization = `Bearer ${t}`;
  return c;
});
export function message(e: unknown) {
  return axios.isAxiosError(e)
    ? e.response?.data?.message ||
        "Unable to reach the server. Please try again."
    : "Something went wrong. Please try again.";
}
