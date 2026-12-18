package microwave;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import microwave.Transitions.Event;
import microwave.Transitions.Mode;
import microwave.Transitions.Outcome;
import microwave.Transitions.Result;
import microwave.Transitions.State;

/** Console adapter for a simulated microwave; only domain events reach the controller. */
public final class Main {
  private Main() {}

  /** Runs until quit or EOF. Defaults to manual ticks and disabled door interlocks. */
  public static void main(final String[] args) throws IOException {
    final var flags = List.of(args);
    final var safe = flags.contains("--safe");
    final var partiallySafe = flags.contains("--partially-safe");
    final var unknownFlag = flags.stream().anyMatch(
        flag -> !flag.equals("--auto") && !flag.equals("--safe") && !flag.equals("--partially-safe"));
    if (unknownFlag || (safe && partiallySafe)) {
      System.err.println("Usage: microwave-java [--safe | --partially-safe] [--auto]");
      System.exit(2);
      return;
    }

    final var autonomous = flags.contains("--auto");
    final var mode = safe ? Mode.SAFE : partiallySafe ? Mode.PARTIALLY_SAFE : Mode.UNSAFE;
    try (final var input = new TerminalInput();
         final var controller = new Controller(mode, autonomous, Main::report)) {
      System.out.println("Microwave Controller");
      System.out.println("Safety: " + switch (mode) {
        case SAFE -> "SAFE";
        case PARTIALLY_SAFE -> "PARTIALLY SAFE (start guarded; opening leaves heat on)";
        case UNSAFE -> "UNSAFE (door interlocks disabled)";
      });
      System.out.println(autonomous ? "Timer: autonomous (1 second)" : "Timer: manual");
      printHelp(autonomous, input.singleKeys());
      printState(Transitions.initialState());

      for (var command = input.readCommand(); command != null; command = input.readCommand()) {
        switch (command.strip().toLowerCase(Locale.ROOT)) {
          case "a" -> controller.handle(Event.ADD_TIME);
          case "s" -> controller.handle(Event.START);
          case "o" -> controller.handle(Event.OPEN_DOOR);
          case "c" -> controller.handle(Event.CLOSE_DOOR);
          case "r" -> controller.handle(Event.RESET);
          case "t" -> {
            if (autonomous) System.out.println("Manual ticks are unavailable in autonomous mode.");
            else controller.handle(Event.TICK);
          }
          case "h" -> printHelp(autonomous, input.singleKeys());
          case "q" -> { return; }
          case "" -> { /* Blank input is not a command. */ }
          default -> System.out.println("Unknown command. Enter h for help.");
        }
      }
    }
  }

  /** Lists the available inputs; a terminal refresh is never a microwave event. */
  private static void printHelp(final boolean autonomous, final boolean singleKeys) {
    System.out.println(singleKeys ? "Press a command key (no Enter):" : "Enter one command per line:");
    System.out.print("""
          [a] Add time    [s] Start    [o] Open door
          [c] Close door  [r] Reset    [h] Help    [q] Quit
        """);
    if (!autonomous) System.out.println("  [t] Tick");
  }

  /** Shows committed changes and explains rejected requests without reprinting unchanged state. */
  private static void report(final Result result) {
    if (result.outcome() == Outcome.ACCEPTED) {
      printState(result.state());
      return;
    }
    System.out.println(switch (result.outcome()) {
      case DOOR_OPEN -> "Rejected: door is open.";
      case NO_TIME -> "Rejected: no time remaining.";
      case ALREADY_RUNNING -> "Rejected: heat is already running.";
      case NOT_RUNNING -> "Rejected: heat is off.";
      case TIME_LIMIT_REACHED -> "Rejected: time is already at the limit.";
      case ACCEPTED -> throw new IllegalStateException("Expected a rejection");
    });
  }

  /** Renders the actual commanded heat, not a value inferred from the door position. */
  private static void printState(final State state) {
    System.out.printf(Locale.ROOT, "Door: %-6s  Heat: %-7s  Time: %02d%n",
        state.door(), state.heat(), state.remaining());
  }
}