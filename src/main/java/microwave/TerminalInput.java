package microwave;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Optional;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.jline.utils.NonBlockingReader;

/** Adapts a real terminal to immediate commands while keeping scripts line-oriented. */
final class TerminalInput implements AutoCloseable {
  private static final int ESCAPE = 0x1b;
  private static final int ESCAPE_WAIT_MS = 50;
  private static final int KEY_WAIT_MS = 250;

  private final BufferedReader lines = new BufferedReader(new InputStreamReader(System.in));
  private final Optional<Terminal> terminal = openTerminal();
  private volatile boolean closed;

  /** Indicates whether commands take effect without Enter. */
  boolean singleKeys() {
    return terminal.isPresent();
  }

  /** Reads a command; EOF, Ctrl-C, and Ctrl-D in raw mode end the session. */
  String readCommand() throws IOException {
    if (!singleKeys()) return lines.readLine();

    final var keys = terminal.orElseThrow().reader();
    // An untimed read holds a JLine lock its shutdown hook needs to restore the terminal.
    int key;
    do {
      if (closed) return null;
      key = keys.read(KEY_WAIT_MS);
    } while (key == NonBlockingReader.READ_EXPIRED);
    if (key == ESCAPE) {
      skipEscapeSequence(keys);
      return "";
    }
    return key < 0 || key == 3 || key == 4 ? null : Character.toString(key);
  }

  /** Consumes a terminal key sequence without letting its trailing letters become commands. */
  private static void skipEscapeSequence(final NonBlockingReader keys) throws IOException {
    final var prefix = keys.read(ESCAPE_WAIT_MS);
    if (prefix != '[' && prefix != 'O') return;

    // CSI and SS3 encode parameters and intermediates before the terminating byte.
    var key = keys.read(ESCAPE_WAIT_MS);
    if (prefix == '[' && key == '[') key = keys.read(ESCAPE_WAIT_MS); // Linux console F1–F5.
    while (key >= 0x20 && key <= 0x3f) key = keys.read(ESCAPE_WAIT_MS);
  }

  /** Leaves redirected streams alone and falls back if a real terminal cannot be opened. */
  private static Optional<Terminal> openTerminal() {
    final var console = System.console();
    if (console == null || !console.isTerminal()) return Optional.empty();

    try {
      final var terminal = TerminalBuilder.builder()
          .provider(TerminalBuilder.PROP_PROVIDER_FFM)
          .dumb(false)
          .devTty(false)
          // Let the JVM handle external signals so JLine's shutdown hook can restore the terminal.
          .nativeSignals(false)
          .graphemeCluster(false)
          .build();
      terminal.enterRawMode();
      return Optional.of(terminal);
    } catch (IOException | IllegalStateException unsupportedTerminal) {
      return Optional.empty();
    }
  }

  /** Closing the JLine terminal restores its original settings. */
  @Override
  public void close() throws IOException {
    closed = true;
    if (singleKeys()) terminal.orElseThrow().close();
  }
}