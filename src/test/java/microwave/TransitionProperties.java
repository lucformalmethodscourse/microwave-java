package microwave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import microwave.Transitions.Door;
import microwave.Transitions.Event;
import microwave.Transitions.Heat;
import microwave.Transitions.Mode;
import microwave.Transitions.Outcome;
import microwave.Transitions.Result;
import microwave.Transitions.State;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tag;

/** Property-based investigation of generated event histories and counterexample shrinking. */
final class TransitionProperties {
  private static final int MAX_HISTORY_LENGTH = 50;

  @Provide
  Arbitrary<List<Event>> eventHistories() {
    return Arbitraries.of(Event.class).list().ofMaxSize(MAX_HISTORY_LENGTH);
  }

  /** MW2–MW3: every reachable state keeps time in 0..99 and requires positive time when running. */
  @Property
  void allVariantsMaintainTimeBoundsAndPositiveHeatingTime(
      @ForAll final Mode mode, @ForAll("eventHistories") final List<Event> history) {
    replay(mode, history, (before, event, result) -> {
      final var after = result.state();
      assertTrue(after.remaining() >= 0 && after.remaining() <= Transitions.MAX_TIME);
      if (after.heat() == Heat.RUNNING) {
        assertTrue(after.remaining() > 0);
      }
    });
  }

  /** MW5–MW11: operation contracts and rejection preservation hold across all three variants. */
  @Property
  void allVariantsSatisfyCommonTransitionLaws(
      @ForAll final Mode mode, @ForAll("eventHistories") final List<Event> history) {
    replay(mode, history, (before, event, result) -> {
      final var after = result.state();
      if (result.outcome() != Outcome.ACCEPTED) {
        assertEquals(before, after);
      }
      switch (event) {
        case ADD_TIME -> {
          if (before.heat() == Heat.OFF && before.remaining() < Transitions.MAX_TIME) {
            assertEquals(Outcome.ACCEPTED, result.outcome());
            assertEquals(before.remaining() + 1, after.remaining());
          }
        }
        case START -> {
          if (before.heat() == Heat.OFF
              && before.remaining() > 0
              && (!mode.guardStart() || before.door() == Door.CLOSED)) {
            assertEquals(Outcome.ACCEPTED, result.outcome());
            assertEquals(Heat.RUNNING, after.heat());
          }
        }
        case OPEN_DOOR -> {
          assertEquals(Outcome.ACCEPTED, result.outcome());
          assertEquals(Door.OPEN, after.door());
          assertEquals(before.remaining(), after.remaining());
        }
        case CLOSE_DOOR -> {
          assertEquals(Outcome.ACCEPTED, result.outcome());
          assertEquals(Door.CLOSED, after.door());
          assertEquals(before.heat(), after.heat());
          assertEquals(before.remaining(), after.remaining());
        }
        case RESET -> {
          assertEquals(Outcome.ACCEPTED, result.outcome());
          assertEquals(before.door(), after.door());
          assertEquals(Heat.OFF, after.heat());
          assertEquals(0, after.remaining());
        }
        case TICK -> {
          if (result.outcome() == Outcome.ACCEPTED) {
            assertEquals(before.remaining() - 1, after.remaining());
            assertEquals(after.remaining() == 0 ? Heat.OFF : Heat.RUNNING, after.heat());
          }
        }
      }
    });
  }

  /** Bounded countdown progress: sufficient consecutive ticks stop any running heater. */
  @Property
  void uninterruptedTicksEventuallyStopHeating(
      @ForAll final Mode mode, @ForAll("eventHistories") final List<Event> history) {
    var current = Transitions.initialState();
    for (final var event : history) {
      current = Transitions.step(current, event, mode).state();
    }
    if (current.heat() != Heat.RUNNING) return;

    final var ticksNeeded = current.remaining();
    for (var tick = 0; tick < ticksNeeded; tick++) {
      final var result = Transitions.step(current, Event.TICK, mode);
      assertEquals(Outcome.ACCEPTED, result.outcome());
      current = result.state();
    }
    assertEquals(Heat.OFF, current.heat());
    assertEquals(0, current.remaining());
  }

  /** MW1 and MW4: in safe mode, every reachable state keeps door safety and opening stops heat. */
  @Property
  void safeModeMaintainsDoorSafetyAndStopsHeatWhenOpened(
      @ForAll("eventHistories") final List<Event> history) {
    replay(Mode.SAFE, history, (before, event, result) -> {
      final var after = result.state();
      if (after.heat() == Heat.RUNNING) {
        assertEquals(Door.CLOSED, after.door());
      }
      if (event == Event.OPEN_DOOR) {
        assertEquals(Heat.OFF, after.heat());
      }
    });
  }

  /** Deliberately failing demo: jqwik discovers and shrinks an unsafe-mode door-safety violation. */
  @Property
  @Tag("failing-demo")
  void unsafeModeViolatesDoorSafety(@ForAll("eventHistories") final List<Event> history) {
    checkDoorSafety(Mode.UNSAFE, history);
  }

  /** Deliberately failing demo: guarding Start alone still shrinks to ADD_TIME -> START -> OPEN_DOOR. */
  @Property
  @Tag("failing-demo")
  void partiallySafeModeViolatesDoorSafety(@ForAll("eventHistories") final List<Event> history) {
    checkDoorSafety(Mode.PARTIALLY_SAFE, history);
  }

  private static void checkDoorSafety(final Mode mode, final List<Event> history) {
    replay(mode, history, (before, event, result) -> {
      final var after = result.state();
      assertTrue(after.heat() == Heat.OFF || after.door() == Door.CLOSED,
          () -> "Door safety violated after " + event + ": " + after);
    });
  }

  @FunctionalInterface
  private interface StepAssertion {
    void check(State before, Event event, Result result);
  }

  private static void replay(
      final Mode mode, final List<Event> history, final StepAssertion assertion) {
    var current = Transitions.initialState();
    for (final var event : history) {
      final var result = Transitions.step(current, event, mode);
      assertion.check(current, event, result);
      current = result.state();
    }
  }
}
