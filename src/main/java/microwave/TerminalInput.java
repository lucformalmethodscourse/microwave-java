package microwave;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Reads single keys on supported terminals and leaves redirected input line-based. */
final class TerminalInput implements AutoCloseable {
  private final BufferedReader input = new BufferedReader(new InputStreamReader(System.in));
  private final Optional<String> savedMode;
  private boolean restored;

  /** Tries noncanonical input only on an interactive terminal; no setup is required for scripts. */
  TerminalInput() {
    savedMode = enableSingleKeys();
    if (singleKeys()) {
      // Ctrl-C bypasses the normal resource close. Leave terminal restoration to a JVM hook there.
      Runtime.getRuntime().addShutdownHook(new Thread(this::close, "restore-terminal"));
    }
  }

  /** Indicates whether the user can enter commands without pressing Enter. */
  boolean singleKeys() {
    return savedMode.isPresent();
  }

  /** Returns one command, or null on EOF (including Ctrl-D in single-key mode). */
  String readCommand() throws IOException {
    if (!singleKeys()) return input.readLine();

    var key = input.read();
    while (key == 0x1b) {
      // Arrow and function keys often send CSI or SS3 sequences ending in a command letter.
      key = input.read();
      if (key == '[' || key == 'O') {
        do {
          key = input.read();
        } while (key >= 0x20 && key <= 0x3f);
        if (key < 0 || key == 4) return null;
        if (key != 0x1b) key = input.read();
      }
    }
    return key < 0 || key == 4 ? null : Character.toString(key);
  }

  /** Restores the original settings once, whether called by normal exit or JVM shutdown. */
  @Override
  public synchronized void close() {
    if (restored || !singleKeys()) return;
    restored = true;
    try {
      stty(savedMode.orElseThrow());
    } catch (IOException exception) {
      System.err.println("Could not restore terminal settings; try running 'stty sane'.");
    }
  }

  /** Saves the entire mode before changing buffering and echo; signal handling stays enabled. */
  private static Optional<String> enableSingleKeys() {
    final var console = System.console();
    final var os = System.getProperty("os.name");
    if (console == null || !console.isTerminal() || !(os.startsWith("Mac") || os.equals("Linux"))) {
      return Optional.empty();
    }
    try {
      final var original = stty("-g");
      if (original.isEmpty()) return Optional.empty();
      stty("-icanon", "-echo", "min", "1", "time", "0");
      return Optional.of(original);
    } catch (IOException exception) {
      return Optional.empty();
    }
  }

  /** Applies settings to inherited stdin rather than the subprocess's default pipe. */
  private static String stty(final String... arguments) throws IOException {
    final var builder = new ProcessBuilder("stty");
    builder.command().addAll(java.util.List.of(arguments));
    final var process = builder.redirectInput(ProcessBuilder.Redirect.INHERIT)
        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    try (final var output = process.getInputStream()) {
      final var result = new String(output.readAllBytes(), StandardCharsets.US_ASCII).strip();
      if (process.waitFor() != 0) throw new IOException("stty failed");
      return result;
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IOException("stty interrupted", exception);
    }
  }
}