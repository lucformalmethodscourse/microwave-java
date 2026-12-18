package microwave;

import java.util.Objects;

/** Pure transition system for the microwave model variants. No clock, I/O, or mutable state. */
public final class Transitions {
  public static final int MAX_TIME = 99;

  private Transitions() {}

  public enum Door { CLOSED, OPEN }

  public enum Heat { OFF, RUNNING }

  /** Controls the two door interlocks independently, matching the TLA+ configurations. */
  public enum Mode {
    UNSAFE(false, false),
    PARTIALLY_SAFE(true, false),
    SAFE(true, true);

    private final boolean guardStart;
    private final boolean stopOnOpen;

    Mode(final boolean guardStart, final boolean stopOnOpen) {
      this.guardStart = guardStart;
      this.stopOnOpen = stopOnOpen;
    }

    /** Whether starting requires the door to be closed (`ImplementStartSafety`). */
    public boolean guardStart() {
      return guardStart;
    }

    /** Whether opening the door turns heating off (`ImplementOpenDoorSafety`). */
    public boolean stopOnOpen() {
      return stopOnOpen;
    }
  }

  public enum Event { ADD_TIME, START, OPEN_DOOR, CLOSE_DOOR, RESET, TICK }

  /** Expected denials are outcomes, not exceptions or caller contract violations. */
  public enum Outcome { ACCEPTED, DOOR_OPEN, NO_TIME, ALREADY_RUNNING, NOT_RUNNING, TIME_LIMIT_REACHED }

  /** Time is bounded and running heat requires positive time. Door safety depends on the mode. */
  public record State(Door door, Heat heat, int remaining) {
    public State {
      Objects.requireNonNull(door);
      Objects.requireNonNull(heat);
      if (remaining < 0 || remaining > MAX_TIME) {
        throw new IllegalArgumentException("Remaining time must be between 0 and " + MAX_TIME);
      }
      if (heat == Heat.RUNNING && remaining == 0) {
        throw new IllegalArgumentException("Running heat requires positive time");
      }
    }
  }

  /** State and outcome after an attempted event, including attempts that leave the state unchanged. */
  public record Result(State state, Outcome outcome) {}

  /** Selects the closed-door initial state from the model's two allowed initial states. */
  public static State initialState() {
    return new State(Door.CLOSED, Heat.OFF, 0);
  }

  /** Computes the resulting state and outcome. Rejections preserve the entire input state. */
  public static Result step(final State before, final Event event, final Mode mode) {
    Objects.requireNonNull(mode);
    final var door = before.door();
    final var heat = before.heat();
    final var remaining = before.remaining();

    return switch (event) {
      case ADD_TIME -> {
        if (heat == Heat.RUNNING) yield new Result(before, Outcome.ALREADY_RUNNING);
        if (remaining == MAX_TIME) yield new Result(before, Outcome.TIME_LIMIT_REACHED);
        yield accepted(door, heat, remaining + 1);
      }
      case START -> {
        if (mode.guardStart() && door == Door.OPEN) yield new Result(before, Outcome.DOOR_OPEN);
        if (heat == Heat.RUNNING) yield new Result(before, Outcome.ALREADY_RUNNING);
        if (remaining == 0) yield new Result(before, Outcome.NO_TIME);
        yield accepted(door, Heat.RUNNING, remaining);
      }
      case OPEN_DOOR -> accepted(Door.OPEN, mode.stopOnOpen() ? Heat.OFF : heat, remaining);
      case CLOSE_DOOR -> accepted(Door.CLOSED, heat, remaining);
      case RESET -> accepted(door, Heat.OFF, 0);
      case TICK -> {
        if (heat == Heat.OFF) yield new Result(before, Outcome.NOT_RUNNING);
        final var nextTime = remaining - 1;
        yield accepted(door, nextTime == 0 ? Heat.OFF : heat, nextTime);
      }
    };
  }

  private static Result accepted(final Door door, final Heat heat, final int remaining) {
    return new Result(new State(door, heat, remaining), Outcome.ACCEPTED);
  }
}