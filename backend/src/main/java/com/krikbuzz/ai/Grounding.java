package com.krikbuzz.ai;

import java.util.*;

/** A finite set of verified claims prevents a model from adding unsupported cricket details. */
public final class Grounding {
  @SuppressWarnings("unchecked")
  public static List<String> commentaryChoices(Map<String, Object> b) {
    var score = (Map<String, Object>) b.get("score");
    String result = b.get("event").toString().toLowerCase(Locale.ROOT).replace('_', ' '),
        total = score.get("runs") + "/" + score.get("wickets"),
        runs = b.get("totalRuns").toString(),
        overs = score.get("overs").toString();
    return List.of(
        b.get("bowler")
            + " to "
            + b.get("batsman")
            + ": "
            + result
            + ", "
            + runs
            + " run(s); the score is "
            + total
            + ".",
        b.get("batsman")
            + " faces "
            + b.get("bowler")
            + ": "
            + result
            + " takes the score to "
            + total
            + " after "
            + overs
            + " overs.",
        "A "
            + result
            + " delivery from "
            + b.get("bowler")
            + " to "
            + b.get("batsman")
            + " produces "
            + runs
            + " run(s), with the score now "
            + total
            + ".");
  }

  public static String validated(Object output, List<String> verified) {
    if (!(output instanceof String s) || !verified.contains(s))
      throw new IllegalArgumentException("Unverified model response");
    return s;
  }
}
