import Summaries from "../components/Summaries";
import PushButton from "../components/PushButton";
import { useState } from "react";
import { useSearchParams, Link } from "react-router-dom";
import { motion, AnimatePresence } from "framer-motion";
import {
  Radio,
  Wifi,
  WifiOff,
  ChevronRight,
  Activity,
  BarChart3,
  Clock,
  ArrowDown,
  RefreshCw,
} from "lucide-react";
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  AreaChart,
  Area,
  CartesianGrid,
} from "recharts";
import { useLive } from "../hooks/useLive";
import { Predict, Leaderboard, ChatPanel, Ask } from "../components/Engagement";
import type { Ball, Match, Innings } from "../types";
export const overs = (legal: number) => `${Math.floor(legal / 6)}.${legal % 6}`;
export function Scorecard({ match }: { match: Match }) {
  const [choice, setChoice] = useState(0),
    i = match.state.innings[Math.min(choice, match.state.innings.length - 1)];
  const chart = i.overs.map((runs, n) => ({
    over: n + 1,
    runs,
    cumulative: i.overs.slice(0, n + 1).reduce((s, x) => s + x, 0),
  }));
  return (
    <>
      <section className="panel scorecard">
        <div className="row">
          <h3>
            <BarChart3 size={18} className="green" /> Full scorecard
          </h3>
          <div className="pills">
            {match.state.innings.map((x, n) => (
              <button
                key={x.number}
                className={choice === n ? "active" : ""}
                onClick={() => setChoice(n)}
              >
                {x.number === 1 ? "India" : "Australia"}
              </button>
            ))}
          </div>
        </div>
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>BATTER</th>
                <th>R</th>
                <th>B</th>
                <th>4s</th>
                <th>6s</th>
                <th>SR</th>
              </tr>
            </thead>
            <tbody>
              {i.batting.map((p, n) => (
                <tr key={p.name}>
                  <td>
                    <b>
                      {p.name}
                      {!p.out && (n === i.striker || n === i.nonStriker)
                        ? " *"
                        : ""}
                    </b>
                    <small>
                      {p.out
                        ? "Dismissed"
                        : n === i.striker || n === i.nonStriker
                          ? "Not out"
                          : "Yet to bat"}
                    </small>
                  </td>
                  <td>
                    <strong>{p.runs}</strong>
                  </td>
                  <td>{p.balls}</td>
                  <td>{p.fours}</td>
                  <td>{p.sixes}</td>
                  <td>
                    {p.balls ? ((p.runs * 100) / p.balls).toFixed(1) : "—"}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="extras row">
          <span>
            Extras: {i.extras}{" "}
            <small>
              (
              {Object.entries(i.extraBreakdown)
                .map(([k, v]) => `${k.toLowerCase().replace("_", " ")} ${v}`)
                .join(", ") || "None"}
              )
            </small>
          </span>
          <strong>
            {i.runs}/{i.wickets} ({overs(i.legal)})
          </strong>
        </div>
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>BOWLER</th>
                <th>O</th>
                <th>M</th>
                <th>R</th>
                <th>W</th>
                <th>ECON</th>
              </tr>
            </thead>
            <tbody>
              {i.bowling.map((p) => (
                <tr key={p.name}>
                  <td>
                    <b>{p.name}</b>
                  </td>
                  <td>{overs(p.legal)}</td>
                  <td>{p.maidens}</td>
                  <td>{p.runs}</td>
                  <td>
                    <strong>{p.wickets}</strong>
                  </td>
                  <td>{p.legal ? ((p.runs * 6) / p.legal).toFixed(2) : "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
      <section className="panel">
        <h3>Runs per over</h3>
        {chart.length ? (
          <div className="chart">
            <ResponsiveContainer width="100%" height={210}>
              <BarChart data={chart}>
                <CartesianGrid
                  strokeDasharray="3 3"
                  stroke="#293335"
                  vertical={false}
                />
                <XAxis dataKey="over" stroke="#829092" />
                <YAxis stroke="#829092" />
                <Tooltip
                  contentStyle={{
                    background: "#182123",
                    border: "1px solid #344244",
                  }}
                />
                <Bar dataKey="runs" fill="#a8ed6b" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        ) : (
          <p className="empty">
            Analytics appear after the first completed over.
          </p>
        )}
        <h3>Innings progression</h3>
        {chart.length > 0 && (
          <ResponsiveContainer width="100%" height={180}>
            <AreaChart data={chart}>
              <XAxis dataKey="over" stroke="#829092" />
              <YAxis stroke="#829092" />
              <Tooltip contentStyle={{ background: "#182123" }} />
              <Area
                dataKey="cumulative"
                stroke="#67b6ef"
                fill="#67b6ef"
                fillOpacity={0.12}
              />
            </AreaChart>
          </ResponsiveContainer>
        )}
        <h3>Fall of wickets</h3>
        {i.fallOfWickets.length ? (
          i.fallOfWickets.map((w) => (
            <div className="row stat-line" key={w.wicket}>
              <span>{w.player}</span>
              <b>
                {w.runs}/{w.wicket} ({w.overs})
              </b>
            </div>
          ))
        ) : (
          <p className="subtle">No wickets have fallen.</p>
        )}
      </section>
    </>
  );
}
function Feed({ balls, cycle }: { balls: Ball[]; cycle: string }) {
  const current = balls.filter((b) => b.cycleId === cycle);
  return (
    <section className="panel feed">
      <div className="row">
        <h3>
          <Radio size={18} className="green" /> Ball-by-ball
        </h3>
        <span className="subtle small-text">
          LATEST FIRST <ArrowDown size={12} />
        </span>
      </div>
      {current.length ? (
        <AnimatePresence initial={false}>
          {current.slice(0, 100).map((b) => (
            <motion.article
              layout
              initial={{ opacity: 0, y: -10 }}
              animate={{ opacity: 1, y: 0 }}
              key={b.seq}
              className={`delivery ${b.isWicket ? "wicket" : b.event === "SIX" ? "six" : b.event === "FOUR" ? "four" : ""}`}
            >
              <div className="delivery-left">
                <span className="over">
                  {b.over}.{b.ball}
                </span>
                <span className="ball-token">
                  {b.isWicket
                    ? "W"
                    : !b.isLegal
                      ? b.event === "WIDE"
                        ? "Wd"
                        : "Nb"
                      : b.totalRuns}
                </span>
              </div>
              <div className="delivery-body">
                <div className="row">
                  <b>
                    {b.event === "SIX"
                      ? "SIX!"
                      : b.event === "FOUR"
                        ? "FOUR!"
                        : b.isWicket
                          ? "WICKET!"
                          : b.event.replaceAll("_", " ")}
                  </b>
                  <span className="delivery-score">
                    {b.score.runs}/{b.score.wickets}
                  </span>
                </div>
                <p>{b.commentary}</p>
                <div className="row">
                  <small>
                    {b.bowler} to {b.batsman}
                  </small>
                  <small className={b.commentaryStatus === "AI" ? "green" : ""}>
                    {b.commentaryStatus === "AI"
                      ? "✧ AI commentary"
                      : "Match feed"}{" "}
                    · #{b.seq}
                  </small>
                </div>
              </div>
            </motion.article>
          ))}
        </AnimatePresence>
      ) : (
        <div className="empty">
          <Activity size={25} />
          <p>A fresh innings. The first ball is on its way.</p>
        </div>
      )}
    </section>
  );
}
function BattingNow({ i }: { i: Innings }) {
  return (
    <section className="panel">
      <h3>At the crease</h3>
      <div className="mini-table">
        <div className="row subtle">
          <span>BATTER</span>
          <span>
            R <em>B</em>
          </span>
        </div>
        {[i.striker, i.nonStriker].map((n, index) => (
          <div className="row crease" key={index}>
            <span>
              {i.batting[n].name}
              {index === 0 && <i className="green"> *</i>}
            </span>
            <span>
              <b>{i.batting[n].runs}</b>
              <em>{i.batting[n].balls}</em>
            </span>
          </div>
        ))}
      </div>
      <div className="partnership">
        <span className="subtle">Current partnership</span>
        <strong>
          {i.partnership} <small>runs · {i.partnershipBalls} balls</small>
        </strong>
      </div>
    </section>
  );
}
export default function MatchCentre() {
  const { match, balls, connection, updated, error } = useLive();
  const [params, setParams] = useSearchParams();
  const tab = params.get("tab") || "Live";
  const offline = connection !== "Live";
  if (!match)
    return (
      <main className="container loading">
        <Radio className="green" size={36} />
        <h2>Connecting to the match…</h2>
        <p>{error || "Preparing your seat at the crease."}</p>
        <Link to="/" className="text-link">
          Back to home
        </Link>
      </main>
    );
  const i = match.state.innings[match.state.current - 1],
    recent = balls
      .filter(
        (b) => b.cycleId === match.state.cycleId && b.innings === i.number,
      )
      .slice(0, 6)
      .reverse();
  return (
    <main className="container match-page">
      <div className="breadcrumbs">
        <Link to="/">Home</Link>
        <ChevronRight size={13} />
        <span>Live match centre</span>
        <span className="simulation-label">
          SIMULATED T20 · CYCLE {match.state.cycle}
        </span>
      </div>
      <section className="match-score panel">
        <div className="row match-meta">
          <div>
            <span className="live-pill">
              <i /> {offline ? "LAST KNOWN SCORE" : "LIVE"}
            </span>
            <span className="subtle">India vs Australia · T20</span>
          </div>
          <span className={`connection ${offline ? "warning" : ""}`}>
            {offline ? <WifiOff size={14} /> : <Wifi size={14} />} {connection}
          </span>
        </div>
        <div className="score-teams">
          <div className={i.number === 1 ? "team active-team" : "team"}>
            <span className="flag">🇮🇳</span>
            <div>
              <h2>India</h2>
              <span>{i.number === 1 ? "Batting" : "First innings"}</span>
            </div>
            <div className="team-total">
              <strong>
                {match.state.innings[0].runs}
                <small>/{match.state.innings[0].wickets}</small>
              </strong>
              <span>({overs(match.state.innings[0].legal)} ov)</span>
            </div>
          </div>
          <span className="score-vs">vs</span>
          <div className={i.number === 2 ? "team active-team" : "team"}>
            <span className="flag">🇦🇺</span>
            <div>
              <h2>Australia</h2>
              <span>{i.number === 2 ? "Batting" : "Second innings"}</span>
            </div>
            <div className="team-total">
              {match.state.innings[1] ? (
                <>
                  <strong>
                    {match.state.innings[1].runs}
                    <small>/{match.state.innings[1].wickets}</small>
                  </strong>
                  <span>({overs(match.state.innings[1].legal)} ov)</span>
                </>
              ) : (
                <b className="yet-to-bat">Yet to bat</b>
              )}
            </div>
          </div>
        </div>
        <div className="score-situation">
          <span>
            {match.state.result ||
              (i.target
                ? `Australia need ${Math.max(0, i.target - i.runs)} runs from ${120 - i.legal} balls`
                : `India are ${i.runs}/${i.wickets} in the first innings`)}
          </span>
          <span className="score-rates">
            CRR <b>{match.score.runRate.toFixed(2)}</b>
            {i.target > 0 && (
              <>
                {" "}
                RRR <b>{match.score.requiredRunRate.toFixed(2)}</b> Target{" "}
                <b>{i.target}</b>
              </>
            )}
          </span>
        </div>
      </section>
      {offline && (
        <div className="offline-banner" role="status">
          <RefreshCw size={15} />{" "}
          {connection === "Offline"
            ? "You’re offline. Showing your saved scorecard."
            : "Reconnecting. Keeping your last known score."}{" "}
          <small>
            Last sync {updated ? new Date(updated).toLocaleTimeString() : "—"}
          </small>
        </div>
      )}
      <div className="mobile-alerts">
        <PushButton />
      </div>
      <div className="match-tabs" role="tablist" aria-label="Match views">
        {["Live", "Scorecard", "Predict", "Chat", "AI"].map((t) => (
          <button
            role="tab"
            aria-selected={tab === t}
            className={tab === t ? "active" : ""}
            key={t}
            onClick={() => setParams({ tab: t })}
          >
            {t === "AI" ? "✧ Ask the Match" : t}
            {t === "Live" && <i className="live-dot" />}
          </button>
        ))}
      </div>
      <div className={`match-grid view-${tab.toLowerCase()}`}>
        <aside className="left-column">
          <BattingNow i={i} />
          <section className="panel match-info">
            <h3>Match details</h3>
            <div className="stat-line row">
              <span>Format</span>
              <b>T20 · 20 overs</b>
            </div>
            <div className="stat-line row">
              <span>Innings</span>
              <b>{i.number} of 2</b>
            </div>
            <div className="stat-line row">
              <span>Match cycle</span>
              <b>#{match.state.cycle}</b>
            </div>
            <div className="stat-line row">
              <span>Latest delivery</span>
              <b>#{match.seq}</b>
            </div>
            <p className="subtle">
              An always-live backend simulation following real cricket scoring
              rules.
            </p>
            <PushButton />
          </section>
          <Leaderboard />
        </aside>
        <div className="centre-column">
          {tab === "Live" ? (
            <>
              <section className="panel recent">
                <div className="row">
                  <h3>This spell</h3>
                  <span className="subtle">LAST 6 DELIVERIES</span>
                </div>
                <div className="recent-balls">
                  {recent.map((b) => (
                    <span
                      className={`ball-token ${b.isWicket ? "red" : b.totalRuns >= 4 ? "boundary" : ""}`}
                      key={b.seq}
                    >
                      {b.isWicket
                        ? "W"
                        : !b.isLegal
                          ? "+" + b.totalRuns
                          : b.totalRuns}
                    </span>
                  ))}
                  {recent.length === 0 && (
                    <span className="subtle">Awaiting first delivery</span>
                  )}
                  <span className="recent-end">
                    <Clock size={15} /> {overs(i.legal)} overs
                  </span>
                </div>
              </section>
              <Summaries cycle={match.state.cycleId} />
              <Feed balls={balls} cycle={match.state.cycleId} />
            </>
          ) : tab === "Scorecard" ? (
            <Scorecard match={match} />
          ) : tab === "Predict" ? (
            <>
              <Predict match={match} offline={offline} />
              <Leaderboard />
            </>
          ) : tab === "Chat" ? (
            <ChatPanel offline={offline} />
          ) : (
            <Ask offline={offline} />
          )}
        </div>
        <aside className="right-column">
          <Predict match={match} offline={offline} />
          <Ask offline={offline} />
          <div className="panel tip">
            <span className="eyebrow green">CRICKET IQ</span>
            <p>
              One over. Six balls.
              <br />
              Endless possibilities.
            </p>
            <small className="subtle">
              Correct prediction: 10 pts
              <br />
              Adjacent bucket: 3 pts
            </small>
          </div>
        </aside>
      </div>
      <div className="sr-only" aria-live="polite">
        Score {i.runs} for {i.wickets} after {overs(i.legal)} overs.{" "}
        {connection}.
      </div>
    </main>
  );
}
