package microwave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import microwave.Transitions.Door;
import microwave.Transitions.Event;
import microwave.Transitions.Heat;
import microwave.Transitions.Mode;
import microwave.Transitions.Outcome;
import microwave.Transitions.Result;
import microwave.Transitions.State;
import org.junit.jupiter.api.Test;

/** Checks the six pure transition rules without a controller, terminal, or wall clock. */
final class TransitionsTest {
  /** A normal countdown reaches zero and switches off atomically on the final tick. */
  @Test
  void countsDownToZero() {
    final var initial = Transitions.initialState();
    assertEquals(new State(Door.CLOSED, Heat.OFF, 0), initial);
    final var one = attempt(initial, Event.ADD_TIME, Outcome.ACCEPTED);
    final var two = attempt(one, Event.ADD_TIME, Outcome.ACCEPTED);
    final var running = attempt(two, Event.START, Outcome.ACCEPTED);
    assertEquals(new State(Door.CLOSED, Heat.RUNNING, 2), running);
    final var almostDone = attempt(running, Event.TICK, Outcome.ACCEPTED);
    assertEquals(new State(Door.CLOSED, Heat.RUNNING, 1), almostDone);
    assertEquals(initial, attempt(almostDone, Event.TICK, Outcome.ACCEPTED));
  }

  /** Opening pauses heating; closing is not permission to resume without a new start. */
  @Test
  void openingStopsHeatingAndClosingDoesNotRestartIt() {
    final var running = new State(Door.CLOSED, Heat.RUNNING, 2);
    final var open = attempt(running, Event.OPEN_DOOR, Outcome.ACCEPTED);
    assertEquals(new State(Door.OPEN, Heat.OFF, 2), open);
    assertEquals(open, attempt(open, Event.START, Outcome.DOOR_OPEN));
    final var closed = attempt(open, Event.CLOSE_DOOR, Outcome.ACCEPTED);
    assertEquals(new State(Door.CLOSED, Heat.OFF, 2), closed);
    assertEquals(running, attempt(closed, Event.START, Outcome.ACCEPTED));
  }

  /** Time can be entered with the door open, but can't exceed the explicit 99-second limit. */
  @Test
  void addsTimeWithDoorOpenUpToTheLimit() {
    final var almostFull = new State(Door.OPEN, Heat.OFF, 98);
    final var full = attempt(almostFull, Event.ADD_TIME, Outcome.ACCEPTED);
    assertEquals(new State(Door.OPEN, Heat.OFF, 99), full);
    assertEquals(full, attempt(full, Event.ADD_TIME, Outcome.TIME_LIMIT_REACHED));
  }

  /** Reset is always accepted and affects heat and time, not the door. */
  @Test
  void resetStopsHeatAndClearsTimeWithoutChangingTheDoor() {
    final var running = new State(Door.CLOSED, Heat.RUNNING, 12);
    assertEquals(Transitions.initialState(), attempt(running, Event.RESET, Outcome.ACCEPTED));
    final var open = new State(Door.OPEN, Heat.OFF, 12);
    assertEquals(new State(Door.OPEN, Heat.OFF, 0), attempt(open, Event.RESET, Outcome.ACCEPTED));
  }

  /** The absence of a state change doesn't make an admitted event a rejection. */
  @Test
  void distinguishesIdempotentEventsFromRejectedEvents() {
    final var closed = Transitions.initialState();
    final var open = new State(Door.OPEN, Heat.OFF, 0);
    assertEquals(closed, attempt(closed, Event.CLOSE_DOOR, Outcome.ACCEPTED));
    assertEquals(closed, attempt(closed, Event.RESET, Outcome.ACCEPTED));
    assertEquals(open, attempt(open, Event.OPEN_DOOR, Outcome.ACCEPTED));
    assertEquals(closed, attempt(closed, Event.START, Outcome.NO_TIME));
    assertEquals(closed, attempt(closed, Event.TICK, Outcome.NOT_RUNNING));
  }

  /** Starting or adding time can't alter an already running countdown. */
  @Test
  void rejectsStartAndAddTimeWhileRunning() {
    final var running = new State(Door.CLOSED, Heat.RUNNING, 3);
    assertEquals(running, attempt(running, Event.START, Outcome.ALREADY_RUNNING));
    assertEquals(running, attempt(running, Event.ADD_TIME, Outcome.ALREADY_RUNNING));
  }

  /** Structurally invalid states aren't ordinary user rejections. */
  @Test
  void refusesInvalidStates() {
    assertThrows(IllegalArgumentException.class, () -> new State(Door.CLOSED, Heat.RUNNING, 0));
    assertThrows(IllegalArgumentException.class, () -> new State(Door.CLOSED, Heat.OFF, -1));
    assertThrows(IllegalArgumentException.class, () -> new State(Door.CLOSED, Heat.OFF, 100));
  }

  /** MW1–MW11: check safety, admission, and effects for the entire finite one-step domain. */
  @Test
  void everyValidStateAndEventSatisfiesTheTransitionRequirements() {
    var cases = 0;
    for (final var door : Door.values()) {
      for (final var heat : Heat.values()) {
        for (var time = 0; time <= 99; time++) {
          if (heat == Heat.RUNNING && (door == Door.OPEN || time == 0)) continue;
          final var before = new State(door, heat, time);
          for (final var event : Event.values()) {
            checkTransition(before, event, Transitions.step(before, event, Mode.SAFE));
            cases++;
          }
        }
      }
    }
    assertEquals(1794, cases);
  }

  /** The two disabled interlocks independently expose violations of MW1. */
  @Test
  void unsafeModeCanStartWithTheDoorOpenAndKeepHeatingWhenOpened() {
    assertFalse(Mode.UNSAFE.guardStart());
    assertFalse(Mode.UNSAFE.stopOnOpen());
    final var open = new State(Door.OPEN, Heat.OFF, 2);
    final var unsafeHeating = new State(Door.OPEN, Heat.RUNNING, 2);
    final var closedHeating = new State(Door.CLOSED, Heat.RUNNING, 2);
    final var violation = new Result(unsafeHeating, Outcome.ACCEPTED);
    assertEquals(violation, Transitions.step(open, Event.START, Mode.UNSAFE));
    assertEquals(violation, Transitions.step(closedHeating, Event.OPEN_DOOR, Mode.UNSAFE));
    final var one = Transitions.step(unsafeHeating, Event.TICK, Mode.UNSAFE);
    assertEquals(new Result(new State(Door.OPEN, Heat.RUNNING, 1), Outcome.ACCEPTED), one);
    assertEquals(new Result(new State(Door.OPEN, Heat.OFF, 0), Outcome.ACCEPTED),
        Transitions.step(one.state(), Event.TICK, Mode.UNSAFE));
  }

  /** Partially safe mode guards start, yet opening during heating still violates MW1. */
  @Test
  void partiallySafeModeGuardsStartButStillLeavesHeatRunningWhenOpened() {
    assertTrue(Mode.PARTIALLY_SAFE.guardStart());
    assertFalse(Mode.PARTIALLY_SAFE.stopOnOpen());
    final var open = new State(Door.OPEN, Heat.OFF, 2);
    assertEquals(new Result(open, Outcome.DOOR_OPEN),
        Transitions.step(open, Event.START, Mode.PARTIALLY_SAFE));

    final var closedHeating = new State(Door.CLOSED, Heat.RUNNING, 2);
    final var unsafeHeating = new State(Door.OPEN, Heat.RUNNING, 2);
    assertEquals(new Result(unsafeHeating, Outcome.ACCEPTED),
        Transitions.step(closedHeating, Event.OPEN_DOOR, Mode.PARTIALLY_SAFE));
    final var one = Transitions.step(unsafeHeating, Event.TICK, Mode.PARTIALLY_SAFE);
    assertEquals(new Result(new State(Door.OPEN, Heat.RUNNING, 1), Outcome.ACCEPTED), one);
    assertEquals(new Result(new State(Door.OPEN, Heat.OFF, 0), Outcome.ACCEPTED),
        Transitions.step(one.state(), Event.TICK, Mode.PARTIALLY_SAFE));
  }

  /** Safe mode enables both door interlocks. */
  @Test
  void safeModeEnablesBothDoorInterlocks() {
    assertTrue(Mode.SAFE.guardStart());
    assertTrue(Mode.SAFE.stopOnOpen());
  }

  /** Expresses action guards and field changes as properties of the before and after states. */
  private static void checkTransition(final State before, final Event event, final Result result) {
    final var after = result.state();
    final var label = before + " + " + event;
    final var running = before.heat() == Heat.RUNNING;
    final var accepted = switch (event) {
      case ADD_TIME -> !running && before.remaining() < 99;
      case START -> !running && before.door() == Door.CLOSED && before.remaining() > 0;
      case TICK -> running;
      case OPEN_DOOR, CLOSE_DOOR, RESET -> true;
    };
    assertTrue(after.remaining() >= 0 && after.remaining() <= 99, label);
    if (after.heat() == Heat.RUNNING) {
      assertEquals(Door.CLOSED, after.door(), label);
      assertTrue(after.remaining() > 0, label);
    }

    assertEquals(accepted, result.outcome() == Outcome.ACCEPTED, label);
    if (!accepted) {
      assertEquals(before, after, label);
      return;
    }

    final var expectedDoor = switch (event) {
      case OPEN_DOOR -> Door.OPEN;
      case CLOSE_DOOR -> Door.CLOSED;
      default -> before.door();
    };
    final var expectedHeat = switch (event) {
      case OPEN_DOOR, RESET -> Heat.OFF;
      case START -> Heat.RUNNING;
      case TICK -> before.remaining() == 1 ? Heat.OFF : Heat.RUNNING;
      case ADD_TIME, CLOSE_DOOR -> before.heat();
    };
    final var expectedTime = switch (event) {
      case ADD_TIME -> before.remaining() + 1;
      case RESET -> 0;
      case TICK -> before.remaining() - 1;
      case START, OPEN_DOOR, CLOSE_DOOR -> before.remaining();
    };
    assertEquals(expectedDoor, after.door(), label);
    assertEquals(expectedHeat, after.heat(), label);
    assertEquals(expectedTime, after.remaining(), label);
  }

  /** Asserts the outcome at each step so histories identify the first failed action. */
  private static State attempt(final State before, final Event event, final Outcome expected) {
    final var result = Transitions.step(before, event, Mode.SAFE);
    assertEquals(expected, result.outcome(), event::name);
    return result.state();
  }
}