package microwave;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import microwave.Microwave.Door;
import microwave.Microwave.Event;
import microwave.Microwave.Heat;
import microwave.Microwave.Mode;
import microwave.Microwave.Outcome;
import microwave.Microwave.State;
import microwave.Microwave.Transition;
import org.junit.jupiter.api.Test;

/** Tests the stateful shell's reporting and ability to supply ticks without console input. */
final class ControllerTest {
  /** Unchanged successes aren't displayed, but expected rejections still reach the display. */
  @Test
  void manualControllerReportsChangesAndRejectionsInOrder() {
    final var reports = new ArrayList<Transition>();
    try (final var controller = new Controller(Mode.SAFE, false, reports::add)) {
      final var noChange = controller.handle(Event.CLOSE_DOOR);
      final var rejected = controller.handle(Event.START);
      final var added = controller.handle(Event.ADD_TIME);
      final var started = controller.handle(Event.START);
      final var finished = controller.handle(Event.TICK);

      assertEquals(Outcome.ACCEPTED, noChange.outcome());
      assertEquals(Outcome.NO_TIME, rejected.outcome());
      assertEquals(new State(Door.CLOSED, Heat.RUNNING, 1), started.state());
      assertEquals(Microwave.initialState(), finished.state());
      assertEquals(List.of(rejected, added, started, finished), reports);
    }
  }

  /** Waits for ordered reports rather than assuming the scheduler fires at exact wall-clock times. */
  @Test
  void autonomousControllerCompletesTheCountdownWithoutManualTicks() throws InterruptedException {
    final var reports = new LinkedBlockingQueue<Transition>();
    try (final var controller = new Controller(Mode.SAFE, true, reports::add)) {
      assertEquals(controller.handle(Event.ADD_TIME), reports.remove());
      assertEquals(controller.handle(Event.ADD_TIME), reports.remove());
      assertEquals(controller.handle(Event.START), reports.remove());

      assertEquals(new Transition(new State(Door.CLOSED, Heat.RUNNING, 1), Outcome.ACCEPTED),
          reports.poll(5, SECONDS));
      assertEquals(new Transition(Microwave.initialState(), Outcome.ACCEPTED),
          reports.poll(5, SECONDS));
    }
  }

  /** In unsafe mode, opening the door does not stop autonomous countdown. */
  @Test
  void unsafeAutonomousCountdownCanFinishWithTheDoorOpen() throws InterruptedException {
    final var reports = new LinkedBlockingQueue<Transition>();
    try (final var controller = new Controller(Mode.UNSAFE, true, reports::add)) {
      assertEquals(controller.handle(Event.ADD_TIME), reports.remove());
      assertEquals(controller.handle(Event.START), reports.remove());
      assertEquals(controller.handle(Event.OPEN_DOOR), reports.remove());
      assertEquals(new Transition(new State(Door.OPEN, Heat.OFF, 0), Outcome.ACCEPTED),
          reports.poll(5, SECONDS));
    }
  }

  /** Closing during active heating ends the controller lifecycle, even with a tick pending. */
  @Test
  void closingAnActiveControllerStopsAcceptingRequests() {
    final var reports = new LinkedBlockingQueue<Transition>();
    final var controller = new Controller(Mode.SAFE, true, reports::add);
    try (controller) {
      controller.handle(Event.ADD_TIME);
      controller.handle(Event.START);
    }
    assertThrows(IllegalStateException.class, () -> controller.handle(Event.TICK));
  }
}