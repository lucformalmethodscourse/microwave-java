package microwave;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import microwave.Transitions.Event;
import microwave.Transitions.Mode;
import microwave.Transitions.Result;
import microwave.Transitions.State;

/** Writes versioned JSON Lines execution evidence for offline runtime verification. */
final class TraceWriter implements AutoCloseable {
  static final int SCHEMA_VERSION = 1;

  @FunctionalInterface
  interface Sink {
    void record(Event event, Result result);
  }

  private final BufferedWriter writer;
  private long step;
  private boolean ended;

  TraceWriter(final Path path, final Mode mode, final boolean autonomous, final State initial)
      throws IOException {
    this(Files.newBufferedWriter(Objects.requireNonNull(path)), mode, autonomous, initial);
  }

  TraceWriter(
      final Writer out, final Mode mode, final boolean autonomous, final State initial)
      throws IOException {
    Objects.requireNonNull(out);
    Objects.requireNonNull(mode);
    Objects.requireNonNull(initial);
    this.writer = out instanceof BufferedWriter buffered ? buffered : new BufferedWriter(out);
    writeLine(String.format(
        "{\"schemaVersion\":%d,\"type\":\"init\",\"mode\":\"%s\",\"autonomous\":%s,\"initial\":%s}",
        SCHEMA_VERSION, mode.name(), autonomous, formatState(initial)));
  }

  /** Records one committed or rejected transition attempt in serialized controller order. */
  synchronized void record(final Event event, final Result result) {
    Objects.requireNonNull(event);
    Objects.requireNonNull(result);
    if (ended) throw new IllegalStateException("TraceWriter is already closed");
    step++;
    try {
      writeLine(String.format(
          "{\"schemaVersion\":%d,\"type\":\"event\",\"step\":%d,\"event\":\"%s\","
              + "\"outcome\":\"%s\",\"state\":%s}",
          SCHEMA_VERSION,
          step,
          event.name(),
          result.outcome().name(),
          formatState(result.state())));
    } catch (IOException error) {
      throw new UncheckedIOException("Failed to write trace event", error);
    }
  }

  /** Marks an abnormal end of observation before closing, if not already ended. */
  synchronized void closeAbnormally(final String reason) throws IOException {
    if (!ended) {
      ended = true;
      writeLine(String.format(
          "{\"schemaVersion\":%d,\"type\":\"end\",\"status\":\"ABNORMAL\","
              + "\"steps\":%d,\"reason\":\"%s\"}",
          SCHEMA_VERSION, step, escapeJson(Objects.requireNonNullElse(reason, "unknown"))));
    }
    writer.close();
  }

  @Override
  public synchronized void close() throws IOException {
    if (!ended) {
      ended = true;
      writeLine(String.format(
          "{\"schemaVersion\":%d,\"type\":\"end\",\"status\":\"NORMAL\",\"steps\":%d}",
          SCHEMA_VERSION, step));
    }
    writer.close();
  }

  private void writeLine(final String line) throws IOException {
    writer.write(line);
    writer.newLine();
    writer.flush();
  }

  private static String formatState(final State state) {
    return String.format(
        "{\"door\":\"%s\",\"heat\":\"%s\",\"remaining\":%d}",
        state.door().name(), state.heat().name(), state.remaining());
  }

  private static String escapeJson(final String value) {
    final var escaped = new StringBuilder(value.length());
    for (var i = 0; i < value.length(); i++) {
      final var ch = value.charAt(i);
      switch (ch) {
        case '"' -> escaped.append("\\\"");
        case '\\' -> escaped.append("\\\\");
        case '\b' -> escaped.append("\\b");
        case '\f' -> escaped.append("\\f");
        case '\n' -> escaped.append("\\n");
        case '\r' -> escaped.append("\\r");
        case '\t' -> escaped.append("\\t");
        default -> {
          if (ch < 0x20) escaped.append(String.format("\\u%04x", (int) ch));
          else escaped.append(ch);
        }
      }
    }
    return escaped.toString();
  }
}
