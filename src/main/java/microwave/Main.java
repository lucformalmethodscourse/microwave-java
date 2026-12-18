package microwave;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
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
    final var options = parseArgs(args);
    if (options.isEmpty()) {
      System.err.println(
          "Usage: microwave-java [--safe | --partially-safe] [--auto] [--trace <file>]");
      System.exit(2);
      return;
    }

    final var config = options.orElseThrow();
    final var initial = Transitions.initialState();
    final Optional<TraceWriter> trace;
    try {
      trace = config.tracePath().isPresent()
          ? Optional.of(new TraceWriter(
              config.tracePath().orElseThrow(), config.mode(), config.autonomous(), initial))
          : Optional.empty();
    } catch (IOException error) {
      System.err.println("Trace error: " + error.getMessage());
      System.exit(1);
      return;
    }

    final TraceWriter.Sink sink = trace.isPresent()
        ? trace.orElseThrow()::record
        : (event, result) -> {};
    try (final var input = new TerminalInput();
         final var controller = new Controller(config.mode(), config.autonomous(), Main::report, sink)) {
      System.out.println("Microwave Controller");
      System.out.println("Safety: " + switch (config.mode()) {
        case SAFE -> "SAFE";
        case PARTIALLY_SAFE -> "PARTIALLY SAFE (start guarded; opening leaves heat on)";
        case UNSAFE -> "UNSAFE (door interlocks disabled)";
      });
      System.out.println(config.autonomous() ? "Timer: autonomous (1 second)" : "Timer: manual");
      printHelp(config.autonomous(), input.singleKeys());
      printState(initial);

      for (var command = input.readCommand(); command != null; command = input.readCommand()) {
        switch (command.strip().toLowerCase(Locale.ROOT)) {
          case "a" -> controller.handle(Event.ADD_TIME);
          case "s" -> controller.handle(Event.START);
          case "o" -> controller.handle(Event.OPEN_DOOR);
          case "c" -> controller.handle(Event.CLOSE_DOOR);
          case "r" -> controller.handle(Event.RESET);
          case "t" -> {
            if (config.autonomous()) {
              System.out.println("Manual ticks are unavailable in autonomous mode.");
            } else {
              controller.handle(Event.TICK);
            }
          }
          case "h" -> printHelp(config.autonomous(), input.singleKeys());
          case "q" -> { break; }
          case "" -> { /* Blank input is not a command. */ }
          default -> System.out.println("Unknown command. Enter h for help.");
        }
        if ("q".equals(command.strip().toLowerCase(Locale.ROOT))) break;
      }
    } catch (IOException | RuntimeException error) {
      if (trace.isPresent()) {
        try {
          trace.orElseThrow().closeAbnormally(error.getMessage());
        } catch (IOException closeError) {
          error.addSuppressed(closeError);
        }
      }
      System.err.println("Session error: " + error.getMessage());
      System.exit(1);
      return;
    }

    if (trace.isPresent()) {
      try {
        trace.orElseThrow().close();
      } catch (IOException error) {
        System.err.println("Trace error: " + error.getMessage());
        System.exit(1);
      }
    }
  }

  private record Options(Mode mode, boolean autonomous, Optional<Path> tracePath) {}

  private static Optional<Options> parseArgs(final String[] args) {
    var safe = false;
    var partiallySafe = false;
    var autonomous = false;
    Optional<Path> tracePath = Optional.empty();

    for (var i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--safe" -> safe = true;
        case "--partially-safe" -> partiallySafe = true;
        case "--auto" -> autonomous = true;
        case "--trace" -> {
          if (i + 1 >= args.length || tracePath.isPresent() || args[i + 1].isEmpty()) {
            return Optional.empty();
          }
          tracePath = Optional.of(Path.of(args[++i]));
        }
        default -> { return Optional.empty(); }
      }
    }
    if (safe && partiallySafe) return Optional.empty();
    final var mode = safe ? Mode.SAFE : partiallySafe ? Mode.PARTIALLY_SAFE : Mode.UNSAFE;
    return Optional.of(new Options(mode, autonomous, tracePath));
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