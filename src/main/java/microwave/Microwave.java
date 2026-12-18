package microwave;

import java.util.Objects;

/** Pure transition system for both variants of the microwave model. No clock, I/O, or mutable state. */
public final class Microwave {
  public static final int MAX_TIME = 99;

  private Microwave() {}

  public enum Door { CLOSED, OPEN }

  public enum Heat { OFF, RUNNING }

  /** Enables or disables the two door interlocks together, as in the TLA+ configurations. */
  public enum Mode { UNSAFE, SAFE }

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

  /** Result of an attempted event; the resulting state alone does not indicate acceptance. */
  public record Transition(State state, Outcome outcome) {}

  /** Selects the closed-door initial state from the model's two allowed initial states. */
  public static State initialState() {
    return new State(Door.CLOSED, Heat.OFF, 0);
  }

  /** Computes the resulting state and outcome. Rejections preserve the entire input state. */
  public static Transition step(final State before, final Event event, final Mode mode) {
    Objects.requireNonNull(mode);
    final var door = before.door();
    final var heat = before.heat();
    final var remaining = before.remaining();

    return switch (event) {
      case ADD_TIME -> {
        if (heat == Heat.RUNNING) yield new Transition(before, Outcome.ALREADY_RUNNING);
        if (remaining == MAX_TIME) yield new Transition(before, Outcome.TIME_LIMIT_REACHED);
        yield accepted(door, heat, remaining + 1);
      }
      case START -> {
        if (mode == Mode.SAFE && door == Door.OPEN) yield new Transition(before, Outcome.DOOR_OPEN);
        if (heat == Heat.RUNNING) yield new Transition(before, Outcome.ALREADY_RUNNING);
        if (remaining == 0) yield new Transition(before, Outcome.NO_TIME);
        yield accepted(door, Heat.RUNNING, remaining);
      }
      case OPEN_DOOR -> accepted(Door.OPEN, mode == Mode.SAFE ? Heat.OFF : heat, remaining);
      case CLOSE_DOOR -> accepted(Door.CLOSED, heat, remaining);
      case RESET -> accepted(door, Heat.OFF, 0);
      case TICK -> {
        if (heat == Heat.OFF) yield new Transition(before, Outcome.NOT_RUNNING);
        final var nextTime = remaining - 1;
        yield accepted(door, nextTime == 0 ? Heat.OFF : heat, nextTime);
      }
    };
  }

  private static Transition accepted(final Door door, final Heat heat, final int remaining) {
    return new Transition(new State(door, heat, remaining), Outcome.ACCEPTED);
  }
}