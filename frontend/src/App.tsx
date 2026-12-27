import { Routes, Route, Link } from "react-router-dom";
import Layout from "./components/Layout";
import Home from "./pages/Home";
import Auth from "./pages/Auth";
import GoogleCallback from "./pages/GoogleCallback";
import MatchCentre from "./pages/MatchCentre";
import Admin from "./pages/Admin";
import { Leaderboard } from "./components/Engagement";
export default function App() {
  return (
    <Layout>
      <Routes>
        <Route path="/" element={<Home />} />
        <Route path="/matches/demo" element={<MatchCentre />} />
        <Route path="/auth/google/callback" element={<GoogleCallback />} />
        <Route path="/login" element={<Auth />} />
        <Route path="/signup" element={<Auth signup />} />
        <Route
          path="/leaderboard"
          element={
            <main className="container leaderboard-page">
              <span className="eyebrow green">BACK YOUR INSTINCTS</span>
              <h1>The fan standings.</h1>
              <p className="subtle">
                Real predictions. Real points. Your next over counts.
              </p>
              <Leaderboard />
              <Link to="/matches/demo?tab=Predict" className="btn">
                Make your prediction ↗
              </Link>
            </main>
          }
        />
        <Route path="/admin" element={<Admin />} />
        <Route
          path="*"
          element={
            <main className="container loading">
              <h1>Outside the boundary.</h1>
              <p>This page doesn’t exist.</p>
              <Link to="/" className="btn">
                Back to home
              </Link>
            </main>
          }
        />
      </Routes>
    </Layout>
  );
}
