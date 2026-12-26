package com.krikbuzz.scoring;

import java.util.*;

public final class Cricket {
  public static final List<String> INDIA =
      List.of(
          "Rohit Sharma",
          "Shubman Gill",
          "Virat Kohli",
          "Suryakumar Yadav",
          "Rishabh Pant",
          "Hardik Pandya",
          "Ravindra Jadeja",
          "Axar Patel",
          "Jasprit Bumrah",
          "Arshdeep Singh",
          "Kuldeep Yadav");
  public static final List<String> AUSTRALIA =
      List.of(
          "Travis Head",
          "Matthew Short",
          "Mitchell Marsh",
          "Glenn Maxwell",
          "Josh Inglis",
          "Tim David",
          "Marcus Stoinis",
          "Pat Cummins",
          "Mitchell Starc",
          "Adam Zampa",
          "Josh Hazlewood");

  public static class Bat {
    public String name;
    public int runs, balls, fours, sixes;
    public boolean out;

    public Bat() {}

    public Bat(String n) {
      name = n;
    }
  }

  public static class Bowl {
    public String name;
    public int legal, runs, wickets, maidens;

    public Bowl() {}

    public Bowl(String n) {
      name = n;
    }
  }

  public static class Innings {
    public int number,
        runs,
        wickets,
        legal,
        extras,
        target,
        striker = 0,
        nonStriker = 1,
        nextBatter = 2,
        bowler = 0,
        overRuns,
        overConceded,
        partnership,
        partnershipBalls;
    public boolean freeHit, started;
    public Map<String, Integer> extraBreakdown = new LinkedHashMap<>();
    public List<Bat> batting = new ArrayList<>();
    public List<Bowl> bowling = new ArrayList<>();
    public List<Integer> overs = new ArrayList<>();
    public List<Map<String, Object>> fallOfWickets = new ArrayList<>();
    public boolean complete;
  }

  public static class State {
    public int cycle = 1, current = 1;
    public String cycleId = "demo-1", result = "";
    public List<Innings> innings = new ArrayList<>();

    public State() {
      innings.add(innings(1, 0));
    }

    public Innings active() {
      return innings.get(current - 1);
    }
  }

  public record Outcome(int batterRuns, int extras, String extraType, boolean wicket) {
    public boolean legal() {
      return !extraType.equals("WIDE") && !extraType.equals("NO_BALL");
    }

    public int total() {
      return batterRuns + extras;
    }
  }

  public static Innings innings(int n, int target) {
    var i = new Innings();
    i.number = n;
    i.target = target;
    var bat = n == 1 ? INDIA : AUSTRALIA;
    var bowl = n == 1 ? AUSTRALIA : INDIA;
    bat.forEach(x -> i.batting.add(new Bat(x)));
    for (int x : new int[] {8, 10, 7, 9, 6}) i.bowling.add(new Bowl(bowl.get(x)));
    return i;
  }

  public static Outcome random(java.util.random.RandomGenerator r) {
    int n = r.nextInt(1000);
    if (n < 35) return new Outcome(0, 1, "WIDE", false);
    if (n < 50) return new Outcome(r.nextInt(2) * 4, 1, "NO_BALL", false);
    if (n < 70) return new Outcome(0, 1, "BYE", false);
    if (n < 90) return new Outcome(0, 1, "LEG_BYE", false);
    if (n < 140) return new Outcome(0, 0, "NONE", true);
    if (n < 410) return new Outcome(0, 0, "NONE", false);
    if (n < 720) return new Outcome(1, 0, "NONE", false);
    if (n < 810) return new Outcome(2, 0, "NONE", false);
    if (n < 820) return new Outcome(3, 0, "NONE", false);
    if (n < 950) return new Outcome(4, 0, "NONE", false);
    return new Outcome(6, 0, "NONE", false);
  }

  public static Map<String, Object> apply(State s, Outcome o) {
    var i = s.active();
    if (i.complete) throw new IllegalStateException("Innings already complete");
    var bat = i.batting.get(i.striker);
    var bowl = i.bowling.get(i.bowler);
    int over = i.legal / 6 + 1, ball = i.legal % 6 + 1;
    boolean wicket = o.wicket && o.legal() && !i.freeHit;
    String event =
        wicket
            ? "WICKET"
            : !o.extraType.equals("NONE")
                ? o.extraType
                : o.batterRuns == 6
                    ? "SIX"
                    : o.batterRuns == 4 ? "FOUR" : o.batterRuns == 0 ? "DOT" : "RUN";
    i.started = true;
    i.runs += o.total();
    i.extras += o.extras;
    i.overRuns += o.total();
    i.partnership += o.total();
    bat.runs += o.batterRuns;
    if (!o.extraType.equals("WIDE")) bat.balls++;
    if (o.batterRuns == 4) bat.fours++;
    if (o.batterRuns == 6) bat.sixes++;
    if (!o.extraType.equals("BYE") && !o.extraType.equals("LEG_BYE")) {
      bowl.runs += o.total();
      i.overConceded += o.total();
    }
    if (o.extras > 0) i.extraBreakdown.merge(o.extraType, o.extras, Integer::sum);
    if (o.legal()) {
      i.legal++;
      bowl.legal++;
      i.partnershipBalls++;
      i.freeHit = false;
    } else if (o.extraType.equals("NO_BALL")) i.freeHit = true;
    if (wicket) {
      bat.out = true;
      i.wickets++;
      bowl.wickets++;
      i.fallOfWickets.add(
          Map.of("player", bat.name, "runs", i.runs, "wicket", i.wickets, "overs", overs(i.legal)));
      i.partnership = 0;
      i.partnershipBalls = 0;
      if (i.nextBatter < 11) i.striker = i.nextBatter++;
    } else if ((o.batterRuns
                + (o.extraType.equals("BYE") || o.extraType.equals("LEG_BYE") ? o.extras : 0))
            % 2
        == 1) swap(i);
    boolean overEnd = o.legal() && i.legal % 6 == 0;
    if (overEnd) {
      if (i.overConceded == 0) bowl.maidens++;
      i.overs.add(i.overRuns);
      i.overRuns = 0;
      i.overConceded = 0;
      swap(i);
      i.bowler = (i.bowler + 1) % i.bowling.size();
      i.started = false;
    }
    i.complete = i.legal >= 120 || i.wickets >= 10 || (i.target > 0 && i.runs >= i.target);
    var e = new LinkedHashMap<String, Object>();
    e.put("innings", i.number);
    e.put("over", over);
    e.put("ball", ball);
    e.put("batsman", bat.name);
    e.put("bowler", bowl.name);
    e.put("batterRuns", o.batterRuns);
    e.put("extras", o.extras);
    e.put("totalRuns", o.total());
    e.put("extraType", o.extraType);
    e.put("isLegal", o.legal());
    e.put("isWicket", wicket);
    e.put("event", event);
    if (wicket) {
      e.put("wicketType", "BOWLED");
      e.put("dismissedPlayer", bat.name);
    }
    e.put("score", score(i));
    e.put("overComplete", overEnd);
    e.put("inningsComplete", i.complete);
    return e;
  }

  public static void swap(Innings i) {
    int x = i.striker;
    i.striker = i.nonStriker;
    i.nonStriker = x;
  }

  public static String overs(int legal) {
    return legal / 6 + "." + legal % 6;
  }

  public static double rate(int runs, int legal) {
    return legal == 0 ? 0 : Math.round(runs * 600.0 / legal) / 100.0;
  }

  public static Map<String, Object> score(Innings i) {
    var m = new LinkedHashMap<String, Object>();
    m.put("runs", i.runs);
    m.put("wickets", i.wickets);
    m.put("overs", overs(i.legal));
    m.put("legalDeliveries", i.legal);
    m.put("runRate", rate(i.runs, i.legal));
    m.put("target", i.target);
    m.put(
        "requiredRunRate",
        i.target == 0 || i.legal >= 120 ? 0 : rate(Math.max(0, i.target - i.runs), 120 - i.legal));
    return m;
  }

  public static int bucket(int runs) {
    return runs <= 5 ? 0 : runs <= 10 ? 1 : 2;
  }

  public static String bucketName(int runs) {
    return List.of("0-5", "6-10", "11+").get(bucket(runs));
  }

  public static int points(String prediction, int runs) {
    int distance = Math.abs(List.of("0-5", "6-10", "11+").indexOf(prediction) - bucket(runs));
    return distance == 0 ? 10 : distance == 1 ? 3 : 0;
  }
}
