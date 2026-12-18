package microwave;

import static com.github.valid8j.classic.Ensures.ensure;
import static com.github.valid8j.pcond.forms.Printables.predicate;

import java.util.Objects;
import microwave.Transitions.Door;
import microwave.Transitions.Event;
import microwave.Transitions.Heat;
import microwave.Transitions.Outcome;
import microwave.Transitions.Result;
import microwave.Transitions.State;

/** Executable MW1–MW11 contracts evaluated independently of the selected implementation mode. */
final class Contracts {
  private Contracts() {}

  @FunctionalInterface
  interface Checker {
    void check(State before, Event event, Result result);
  }

  private record Step(State before, Event event, Result result) {}

  /** Evaluates state invariants (MW1–MW3) and transition postconditions (MW4–MW11). */
  static void checkTransition(final State before, final Event event, final Result result) {
    Objects.requireNonNull(before);
    Objects.requireNonNull(event);
    Objects.requireNonNull(result);

    checkState(result.state());

    final var step = new Step(before, event, result);
    ensure(step, predicate("MW4:openingStopsHeating",
        s -> s.event() != Event.OPEN_DOOR
            || (s.result().state().door() == Door.OPEN
                && s.result().state().heat() == Heat.OFF
                && s.result().state().remaining() == s.before().remaining())));
    ensure(step, predicate("MW5:closingDoesNotStartHeating",
        s -> s.event() != Event.CLOSE_DOOR
            || (s.result().state().door() == Door.CLOSED
                && s.result().state().heat() == s.before().heat()
                && s.result().state().remaining() == s.before().remaining())));
    ensure(step, predicate("MW6:resetClearsTimeAndHeat",
        s -> s.event() != Event.RESET
            || (s.result().state().heat() == Heat.OFF
                && s.result().state().remaining() == 0
                && s.result().state().door() == s.before().door())));
    ensure(step, predicate("MW7:tickDecrementsTime",
        s -> s.event() != Event.TICK
            || s.result().outcome() != Outcome.ACCEPTED
            || s.result().state().remaining() == s.before().remaining() - 1));
    ensure(step, predicate("MW8:finalTickStopsHeating",
        s -> s.event() != Event.TICK
            || s.result().outcome() != Outcome.ACCEPTED
            || s.before().remaining() != 1
            || s.result().state().heat() == Heat.OFF));
    ensure(step, predicate("MW9:rejectionPreservesState",
        s -> s.result().outcome() == Outcome.ACCEPTED
            || s.result().state().equals(s.before())));
    ensure(step, predicate("MW10:validStartInitiatesHeating",
        s -> s.event() != Event.START
            || s.before().door() != Door.CLOSED
            || s.before().heat() != Heat.OFF
            || s.before().remaining() <= 0
            || (s.result().outcome() == Outcome.ACCEPTED
                && s.result().state().heat() == Heat.RUNNING)));
    ensure(step, predicate("MW11:addTimeIncrementsTime",
        s -> s.event() != Event.ADD_TIME
            || s.before().heat() != Heat.OFF
            || s.before().remaining() >= Transitions.MAX_TIME
            || (s.result().outcome() == Outcome.ACCEPTED
                && s.result().state().remaining() == s.before().remaining() + 1)));
  }

  /** Evaluates state invariants MW1–MW3; MW12 is temporal and not an operation contract. */
  static void checkState(final State state) {
    Objects.requireNonNull(state);
    ensure(state, predicate("MW1:doorSafe",
        s -> s.heat() == Heat.OFF || s.door() == Door.CLOSED));
    ensure(state, predicate("MW2:heatingRequiresTime",
        s -> s.heat() == Heat.OFF || s.remaining() > 0));
    ensure(state, predicate("MW3:timeWithinBounds",
        s -> s.remaining() >= 0 && s.remaining() <= Transitions.MAX_TIME));
  }

  /** Identifies valid8j contract failures so the CLI can distinguish them from I/O errors. */
  static boolean isViolation(final Throwable error) {
    return error.getClass().getPackageName().startsWith("com.github.valid8j");
  }
}
