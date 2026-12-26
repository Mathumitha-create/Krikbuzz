import { Link } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import {
  ArrowRight,
  ArrowUpRight,
  Radio,
  Sparkles,
  Target,
  MessagesSquare,
  ChevronRight,
  ShieldCheck,
  Zap,
} from "lucide-react";
import { api } from "../services/api";
import type { Match } from "../types";
export default function Home() {
  const { data: match, isError } = useQuery<Match>({
    queryKey: ["preview"],
    queryFn: async () => (await api.get("/api/matches/demo")).data,
    refetchInterval: 15000,
  });
  const i = match?.state.innings[match.state.current - 1];
  return (
    <main>
      <section className="hero container">
        <div className="hero-copy">
          <div className="eyebrow">
            <span className="live-dot" /> THE GAME NEVER STOPS
          </div>
          <h1>
            Every Ball.
            <br />
            Every Moment.
            <br />
            <span>Live.</span>
          </h1>
          <p>
            Your front-row seat to cricket. Follow every delivery, call the next
            over, and experience the game together.
          </p>
          <div className="hero-actions">
            <Link className="btn" to="/matches/demo">
              Watch live match <ArrowUpRight size={18} />
            </Link>
            <a href="#experience" className="text-link">
              Explore the experience <ArrowRight size={16} />
            </a>
          </div>
          <div className="hero-proof">
            <span>
              <Radio size={15} /> Ball-by-ball updates
            </span>
            <span>
              <ShieldCheck size={15} /> Match-grounded insights
            </span>
          </div>
        </div>
        <div className="hero-visual">
          <img
            src="/stadium.jpg"
            alt="Floodlit cricket stadium seen from the stands"
          />
          <div className="visual-shade" />
          <div className="stadium-label">
            <span className="live-pill">
              <i /> LIVE CRICKET
            </span>
            <span>T20 MATCH CENTRE</span>
          </div>
          <div className="hero-match">
            <div className="row">
              <span className="eyebrow">INDIA vs AUSTRALIA</span>
              <span className="subtle">Always-live simulation</span>
            </div>
            <div className="preview-teams">
              <div>
                <span className="flag">🇮🇳</span>
                <b>IND</b>
                <strong>
                  {match
                    ? `${match.state.innings[0].runs}/${match.state.innings[0].wickets}`
                    : "—"}
                </strong>
                <small>
                  {match
                    ? `${Math.floor(match.state.innings[0].legal / 6)}.${match.state.innings[0].legal % 6} overs`
                    : "Waiting for server"}
                </small>
              </div>
              <span className="vs">VS</span>
              <div>
                <span className="flag">🇦🇺</span>
                <b>AUS</b>
                <strong>
                  {match?.state.innings[1]
                    ? `${match.state.innings[1].runs}/${match.state.innings[1].wickets}`
                    : "Yet to bat"}
                </strong>
                <small>
                  {match?.state.current === 2 ? "Chasing" : "Second innings"}
                </small>
              </div>
            </div>
            <Link to="/matches/demo" className="preview-bottom">
              <span>
                <i className="live-dot" />{" "}
                {isError
                  ? "Server unavailable"
                  : i
                    ? `Innings ${i.number} · ${match?.score.runRate} current run rate`
                    : "Connecting to match…"}
              </span>
              <ChevronRight size={18} />
            </Link>
          </div>
        </div>
      </section>
      <div className="ticker">
        <div className="container">
          <span>
            <Zap size={16} /> THIS IS YOUR MATCHDAY
          </span>
          <span>Live scores</span>
          <i />
          <span>Smarter insights</span>
          <i />
          <span>Fan predictions</span>
          <i />
          <span>One cricket community</span>
        </div>
      </div>
      <section className="container experience" id="experience">
        <div className="section-head">
          <div>
            <div className="eyebrow green">CLOSER TO THE GAME</div>
            <h2>More than a score.</h2>
          </div>
          <p>
            Feel the momentum. Back your instincts.
            <br />
            Never miss what matters.
          </p>
        </div>
        <div className="feature-grid">
          {[
            {
              icon: Radio,
              n: "01",
              title: "Every delivery, instantly.",
              text: "A live match feed that keeps you in the moment. Reconnect and catch every ball you missed.",
              tag: "LIVE MATCH CENTRE",
              to: "/matches/demo",
            },
            {
              icon: Sparkles,
              n: "02",
              title: "Ask better questions.",
              text: "Who’s leading the innings? Let verified match statistics tell the story behind the score.",
              tag: "ASK THE MATCH",
              to: "/matches/demo?tab=AI",
            },
            {
              icon: Target,
              n: "03",
              title: "Trust your cricket instinct.",
              text: "Call the next over. Earn points for your predictions and climb the fan leaderboard.",
              tag: "PREDICT & COMPETE",
              to: "/matches/demo?tab=Predict",
            },
            {
              icon: MessagesSquare,
              n: "04",
              title: "A game best shared.",
              text: "Join the conversation with fellow fans in a real-time, moderated match room.",
              tag: "FAN COMMUNITY",
              to: "/matches/demo?tab=Chat",
            },
          ].map((f) => (
            <Link to={f.to} className="feature-card" key={f.n}>
              <div className="row">
                <f.icon size={24} />
                <span className="feature-number">{f.n}</span>
              </div>
              <h3>{f.title}</h3>
              <p>{f.text}</p>
              <div className="row">
                <span className="eyebrow">{f.tag}</span>
                <ArrowUpRight size={17} />
              </div>
            </Link>
          ))}
        </div>
      </section>
      <section className="container closing">
        <div>
          <span className="eyebrow green">READY WHEN YOU ARE</span>
          <h2>The next ball could change everything.</h2>
        </div>
        <Link to="/matches/demo" className="btn">
          Get in the game <ArrowRight size={18} />
        </Link>
      </section>
    </main>
  );
}
