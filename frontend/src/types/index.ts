export interface Bat {
  name: string;
  runs: number;
  balls: number;
  fours: number;
  sixes: number;
  out: boolean;
}
export interface Bowl {
  name: string;
  legal: number;
  runs: number;
  wickets: number;
  maidens: number;
}
export interface Innings {
  number: number;
  runs: number;
  wickets: number;
  legal: number;
  extras: number;
  target: number;
  striker: number;
  nonStriker: number;
  started: boolean;
  complete: boolean;
  batting: Bat[];
  bowling: Bowl[];
  overs: number[];
  overRuns: number;
  partnership: number;
  partnershipBalls: number;
  extraBreakdown: Record<string, number>;
  fallOfWickets: {
    player: string;
    runs: number;
    wicket: number;
    overs: string;
  }[];
}
export interface State {
  cycle: number;
  cycleId: string;
  current: number;
  innings: Innings[];
  result: string;
}
export interface Match {
  id: string;
  name: string;
  status: string;
  seq: number;
  state: State;
  score: {
    runs: number;
    wickets: number;
    overs: string;
    runRate: number;
    target: number;
    requiredRunRate: number;
  };
  aiAvailable: boolean;
}
export interface Ball {
  type: "ball";
  seq: number;
  cycleId: string;
  innings: number;
  over: number;
  ball: number;
  batsman: string;
  bowler: string;
  totalRuns: number;
  isWicket: boolean;
  isLegal: boolean;
  event: string;
  timestamp: string;
  commentary: string;
  commentaryStatus: string;
  score: Match["score"];
  state: State;
}
export interface User {
  id: string;
  name: string;
  email: string;
  role: "FAN" | "ADMIN";
}
export interface Chat {
  id: string;
  text: string;
  name: string;
  created_at: string;
}
export interface Rank {
  id: string;
  name: string;
  points: number;
  predictions: number;
}
