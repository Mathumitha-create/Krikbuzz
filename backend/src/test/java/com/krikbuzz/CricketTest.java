package com.krikbuzz;

import static org.junit.jupiter.api.Assertions.*;

import com.krikbuzz.scoring.Cricket;
import org.junit.jupiter.api.Test;

class CricketTest {
  @Test
  void extrasAndFreeHit() {
    var s = new Cricket.State();
    Cricket.apply(s, new Cricket.Outcome(0, 1, "WIDE", false));
    assertEquals(0, s.active().legal);
    Cricket.apply(s, new Cricket.Outcome(4, 1, "NO_BALL", false));
    assertEquals(6, s.active().runs);
    assertEquals(0, s.active().legal);
    assertTrue(s.active().freeHit);
    Cricket.apply(s, new Cricket.Outcome(0, 0, "NONE", true));
    assertEquals(0, s.active().wickets);
    assertEquals(1, s.active().legal);
    assertFalse(s.active().freeHit);
  }

  @Test
  void strikeAndOver() {
    var s = new Cricket.State();
    Cricket.apply(s, new Cricket.Outcome(1, 0, "NONE", false));
    assertEquals(1, s.active().striker);
    for (int n = 0; n < 5; n++) Cricket.apply(s, new Cricket.Outcome(0, 0, "NONE", false));
    assertEquals(0, s.active().striker);
    assertEquals(1, s.active().bowler);
    assertEquals("1.0", Cricket.overs(s.active().legal));
  }

  @Test
  void inningsEndsAtTenWickets() {
    var s = new Cricket.State();
    for (int n = 0; n < 10; n++) Cricket.apply(s, new Cricket.Outcome(0, 0, "NONE", true));
    assertTrue(s.active().complete);
    assertEquals(10, s.active().wickets);
    assertThrows(
        IllegalStateException.class,
        () -> Cricket.apply(s, new Cricket.Outcome(0, 0, "NONE", false)));
  }

  @Test
  void inningsEndsAt120AndTarget() {
    var s = new Cricket.State();
    for (int n = 0; n < 120; n++) Cricket.apply(s, new Cricket.Outcome(0, 0, "NONE", false));
    assertTrue(s.active().complete);
    var t = new Cricket.State();
    t.current = 2;
    t.innings.add(Cricket.innings(2, 5));
    Cricket.apply(t, new Cricket.Outcome(6, 0, "NONE", false));
    assertTrue(t.active().complete);
  }

  @Test
  void ratesAndBuckets() {
    assertEquals(0, Cricket.rate(0, 0));
    assertEquals(8.0, Cricket.rate(16, 12));
    assertEquals(10, Cricket.points("6-10", 8));
    assertEquals(3, Cricket.points("0-5", 8));
    assertEquals(0, Cricket.points("11+", 3));
    assertEquals("0-5", Cricket.bucketName(5));
    assertEquals("6-10", Cricket.bucketName(10));
    assertEquals("11+", Cricket.bucketName(11));
  }

  @Test
  void byesDoNotCountAgainstBowlerOrBatter() {
    var s = new Cricket.State();
    Cricket.apply(s, new Cricket.Outcome(0, 2, "BYE", false));
    assertEquals(2, s.active().runs);
    assertEquals(0, s.active().batting.getFirst().runs);
    assertEquals(0, s.active().bowling.getFirst().runs);
    assertEquals(1, s.active().legal);
  }

  @Test
  void thousandsOfOutcomesPreserveInvariants() {
    for (int seed = 0; seed < 100; seed++) {
      var s = new Cricket.State();
      var r = new java.util.Random(seed);
      while (!s.active().complete) {
        Cricket.apply(s, Cricket.random(r));
        var i = s.active();
        assertEquals(i.runs, i.batting.stream().mapToInt(x -> x.runs).sum() + i.extras);
        assertTrue(i.striker < 11);
        assertTrue(i.nonStriker < 11);
        assertTrue(i.wickets <= 10);
        assertTrue(i.legal <= 120);
      }
    }
  }
}
