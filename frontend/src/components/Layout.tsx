import { Link, NavLink } from "react-router-dom";
import { Activity, ArrowUpRight, Sun, Moon, LogOut } from "lucide-react";
import { useState } from "react";
import { useAuth } from "../stores/auth";
export function Logo() {
  return (
    <Link to="/" className="logo">
      <span className="logo-icon">
        <Activity size={23} />
      </span>
      krikbuzz<span className="logo-live">LIVE</span>
    </Link>
  );
}
export default function Layout({ children }: { children: React.ReactNode }) {
  const { user, logout } = useAuth();
  const [light, setLight] = useState(localStorage.getItem("theme") === "light");
  return (
    <div data-theme={light ? "light" : "dark"} className="app">
      <header className="site-header">
        <div className="container nav">
          <Logo />
          <nav aria-label="Main navigation">
            <NavLink to="/" end>
              Home
            </NavLink>
            <NavLink to="/matches/demo">
              Live matches <i className="live-dot" />
            </NavLink>
            <NavLink to="/leaderboard">Leaderboard</NavLink>
            {user?.role === "ADMIN" && <NavLink to="/admin">Admin</NavLink>}
          </nav>
          <div className="nav-actions">
            <button
              className="icon-btn"
              aria-label="Toggle color theme"
              onClick={() => {
                localStorage.setItem("theme", light ? "dark" : "light");
                setLight(!light);
              }}
            >
              {light ? <Moon size={18} /> : <Sun size={18} />}
            </button>
            {user ? (
              <>
                <span className="user-name">{user.name.split(" ")[0]}</span>
                <button
                  className="icon-btn"
                  aria-label="Sign out"
                  onClick={logout}
                >
                  <LogOut size={18} />
                </button>
              </>
            ) : (
              <Link to="/login" className="btn small">
                Sign in <ArrowUpRight size={15} />
              </Link>
            )}
          </div>
        </div>
      </header>
      {children}
      <footer className="container footer">
        <Logo />
        <span>Made for the love of the game.</span>
        <small>Backend cricket simulation · Real fan competition</small>
      </footer>
    </div>
  );
}
