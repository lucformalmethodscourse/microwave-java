package microwave;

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

/** Verifies MW1–MW11 contracts across all modes and a non-vacuity test fixture. */
final class ContractsTest {
  @Test
  void allSafeOneStepTransitionsSatisfyContracts() {
    for (final var door : Door.values()) {
      for (final var heat : Heat.values()) {
        for (var time = 0; time <= Transitions.MAX_TIME; time++) {
          if (heat == Heat.RUNNING && (door == Door.OPEN || time == 0)) continue;
          final var before = new State(door, heat, time);
          for (final var event : Event.values()) {
            Contracts.checkTransition(before, event, Transitions.step(before, event, Mode.SAFE));
          }
        }
      }
    }
  }

  @Test
  void unsafeModeViolatesMw1OnOpenDoorStartAndOpening() {
    final var openReady = new State(Door.OPEN, Heat.OFF, 1);
    final var openStart = Transitions.step(openReady, Event.START, Mode.UNSAFE);
    final var startError = assertThrows(
        RuntimeException.class, () -> Contracts.checkTransition(openReady, Event.START, openStart));
    assertTrue(Contracts.isViolation(startError));
    assertTrue(startError.getMessage().contains("MW1:doorSafe"), startError.getMessage());

    final var running = new State(Door.CLOSED, Heat.RUNNING, 1);
    final var openRunning = Transitions.step(running, Event.OPEN_DOOR, Mode.UNSAFE);
    final var openError = assertThrows(
        RuntimeException.class,
        () -> Contracts.checkTransition(running, Event.OPEN_DOOR, openRunning));
    assertTrue(openError.getMessage().contains("MW1:doorSafe"), openError.getMessage());
  }

  @Test
  void partiallySafeModePassesOpenDoorStartAndFailsOpeningWhileHeating() {
    final var openReady = new State(Door.OPEN, Heat.OFF, 1);
    Contracts.checkTransition(
        openReady, Event.START, Transitions.step(openReady, Event.START, Mode.PARTIALLY_SAFE));

    final var running = new State(Door.CLOSED, Heat.RUNNING, 1);
    final var openRunning = Transitions.step(running, Event.OPEN_DOOR, Mode.PARTIALLY_SAFE);
    final var error = assertThrows(
        RuntimeException.class,
        () -> Contracts.checkTransition(running, Event.OPEN_DOOR, openRunning));
    assertTrue(error.getMessage().contains("MW1:doorSafe"), error.getMessage());
  }

  /** A microwave that never starts heating satisfies MW1–MW9 yet fails MW10. */
  @Test
  void neverHeatingFixtureDemonstratesNonVacuityViaMw10() {
    final var ready = new State(Door.CLOSED, Heat.OFF, 1);
    final var noOpStart = new Result(ready, Outcome.ACCEPTED);
    final var error = assertThrows(
        RuntimeException.class, () -> Contracts.checkTransition(ready, Event.START, noOpStart));
    assertTrue(error.getMessage().contains("MW10:validStartInitiatesHeating"), error.getMessage());
  }
}
