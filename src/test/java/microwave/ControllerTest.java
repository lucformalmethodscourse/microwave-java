package microwave;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import microwave.Transitions.Door;
import microwave.Transitions.Event;
import microwave.Transitions.Heat;
import microwave.Transitions.Mode;
import microwave.Transitions.Outcome;
import microwave.Transitions.Result;
import microwave.Transitions.State;
import org.junit.jupiter.api.Test;

/** Tests the stateful shell's reporting and ability to supply ticks without console input. */
final class ControllerTest {
  /** Unchanged successes aren't displayed, but expected rejections still reach the display. */
  @Test
  void manualControllerReportsChangesAndRejectionsInOrder() {
    final var reports = new ArrayList<Result>();
    try (final var controller = new Controller(Mode.SAFE, false, reports::add)) {
      final var noChange = controller.handle(Event.CLOSE_DOOR);
      final var rejected = controller.handle(Event.START);
      final var added = controller.handle(Event.ADD_TIME);
      final var started = controller.handle(Event.START);
      final var finished = controller.handle(Event.TICK);

      assertEquals(Outcome.ACCEPTED, noChange.outcome());
      assertEquals(Outcome.NO_TIME, rejected.outcome());
      assertEquals(new State(Door.CLOSED, Heat.RUNNING, 1), started.state());
      assertEquals(Transitions.initialState(), finished.state());
      assertEquals(List.of(rejected, added, started, finished), reports);
    }
  }

  /** Waits for ordered reports rather than assuming the scheduler fires at exact wall-clock times. */
  @Test
  void autonomousControllerCompletesTheCountdownWithoutManualTicks() throws InterruptedException {
    final var reports = new LinkedBlockingQueue<Result>();
    try (final var controller = new Controller(Mode.SAFE, true, reports::add)) {
      assertEquals(controller.handle(Event.ADD_TIME), reports.remove());
      assertEquals(controller.handle(Event.ADD_TIME), reports.remove());
      assertEquals(controller.handle(Event.START), reports.remove());

      assertEquals(new Result(new State(Door.CLOSED, Heat.RUNNING, 1), Outcome.ACCEPTED),
          reports.poll(5, SECONDS));
      assertEquals(new Result(Transitions.initialState(), Outcome.ACCEPTED),
          reports.poll(5, SECONDS));
    }
  }

  /** In unsafe mode, opening the door does not stop autonomous countdown. */
  @Test
  void unsafeAutonomousCountdownCanFinishWithTheDoorOpen() throws InterruptedException {
    final var reports = new LinkedBlockingQueue<Result>();
    try (final var controller = new Controller(Mode.UNSAFE, true, reports::add)) {
      assertEquals(controller.handle(Event.ADD_TIME), reports.remove());
      assertEquals(controller.handle(Event.START), reports.remove());
      assertEquals(controller.handle(Event.OPEN_DOOR), reports.remove());
      assertEquals(new Result(new State(Door.OPEN, Heat.OFF, 0), Outcome.ACCEPTED),
          reports.poll(5, SECONDS));
    }
  }

  /** In partially safe mode, starting with door open is rejected, yet opening keeps autonomous ticks running. */
  @Test
  void partiallySafeAutonomousCountdownRejectsOpenStartButFinishesAfterOpening()
      throws InterruptedException {
    final var reports = new LinkedBlockingQueue<Result>();
    try (final var controller = new Controller(Mode.PARTIALLY_SAFE, true, reports::add)) {
      assertEquals(controller.handle(Event.OPEN_DOOR), reports.remove());
      assertEquals(controller.handle(Event.ADD_TIME), reports.remove());
      final var rejected = controller.handle(Event.START);
      assertEquals(Outcome.DOOR_OPEN, rejected.outcome());
      assertEquals(rejected, reports.remove());

      assertEquals(controller.handle(Event.CLOSE_DOOR), reports.remove());
      assertEquals(controller.handle(Event.START), reports.remove());
      assertEquals(controller.handle(Event.OPEN_DOOR), reports.remove());
      assertEquals(new Result(new State(Door.OPEN, Heat.OFF, 0), Outcome.ACCEPTED),
          reports.poll(5, SECONDS));
    }
  }

  /** Trace sink receives every attempted event, including no-ops and autonomous ticks, before display filtering. */
  @Test
  void traceSinkRecordsNoOpsRejectionsAndAutonomousTicksInOrder() throws InterruptedException {
    final var reports = new LinkedBlockingQueue<Result>();
    final var traced = new LinkedBlockingQueue<String>();
    try (final var controller = new Controller(
        Mode.SAFE,
        true,
        reports::add,
        (event, result) -> traced.add(event + ":" + result.outcome() + ":" + result.state().remaining()))) {
      controller.handle(Event.CLOSE_DOOR);
      controller.handle(Event.START);
      controller.handle(Event.ADD_TIME);
      controller.handle(Event.START);

      assertEquals("CLOSE_DOOR:ACCEPTED:0", traced.take());
      assertEquals("START:NO_TIME:0", traced.take());
      assertEquals("ADD_TIME:ACCEPTED:1", traced.take());
      assertEquals("START:ACCEPTED:1", traced.take());
      assertEquals("TICK:ACCEPTED:0", traced.poll(5, SECONDS));
      assertEquals(4, reports.size());
    }
  }

  /** Trace recording happens before contract checking, and timer failures notify the session handler. */
  @Test
  void recordsCommittedTransitionBeforeContractFailureAndPropagatesTimerFailure()
      throws InterruptedException {
    final var events = new LinkedBlockingQueue<String>();
    final var asyncErrors = new LinkedBlockingQueue<Throwable>();
    final var controller = new Controller(
        Mode.SAFE,
        true,
        result -> {},
        (event, result) -> events.add(event.name() + ":" + result.state().remaining()),
        (before, event, result) -> {
          if (event == Event.TICK) throw new IllegalStateException("simulated tick contract failure");
        },
        asyncErrors::add);

    try (controller) {
      controller.handle(Event.ADD_TIME);
      controller.handle(Event.START);
      assertEquals("ADD_TIME:1", events.take());
      assertEquals("START:1", events.take());
      assertEquals("TICK:0", events.poll(5, SECONDS));
      final var failure = asyncErrors.poll(5, SECONDS);
      assertEquals("simulated tick contract failure", failure.getMessage());
      assertThrows(IllegalStateException.class, () -> controller.handle(Event.ADD_TIME));
    }
  }

  /** Closing during active heating ends the controller lifecycle, even with a tick pending. */
  @Test
  void closingAnActiveControllerStopsAcceptingRequests() {
    final var reports = new LinkedBlockingQueue<Result>();
    final var controller = new Controller(Mode.SAFE, true, reports::add);
    try (controller) {
      controller.handle(Event.ADD_TIME);
      controller.handle(Event.START);
    }
    assertThrows(IllegalStateException.class, () -> controller.handle(Event.TICK));
  }
}