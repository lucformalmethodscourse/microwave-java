package microwave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.List;
import microwave.Transitions.Door;
import microwave.Transitions.Event;
import microwave.Transitions.Heat;
import microwave.Transitions.Mode;
import microwave.Transitions.Outcome;
import microwave.Transitions.Result;
import microwave.Transitions.State;
import org.junit.jupiter.api.Test;

/** Verifies versioned JSON Lines records, ordering, termination status, and write failures. */
final class TraceWriterTest {
  @Test
  void writesInitOrderedEventsIncludingNoOpsAndRejectionsAndNormalEnd() throws IOException {
    final var out = new StringWriter();
    final var initial = Transitions.initialState();
    try (final var writer = new TraceWriter(out, Mode.SAFE, false, initial)) {
      writer.record(Event.CLOSE_DOOR, new Result(initial, Outcome.ACCEPTED));
      writer.record(Event.START, new Result(initial, Outcome.NO_TIME));
      final var added = new State(Door.CLOSED, Heat.OFF, 1);
      writer.record(Event.ADD_TIME, new Result(added, Outcome.ACCEPTED));
    }

    assertEquals(
        List.of(
            "{\"schemaVersion\":1,\"type\":\"init\",\"mode\":\"SAFE\",\"autonomous\":false,"
                + "\"initial\":{\"door\":\"CLOSED\",\"heat\":\"OFF\",\"remaining\":0}}",
            "{\"schemaVersion\":1,\"type\":\"event\",\"step\":1,\"event\":\"CLOSE_DOOR\","
                + "\"outcome\":\"ACCEPTED\",\"state\":{\"door\":\"CLOSED\",\"heat\":\"OFF\","
                + "\"remaining\":0}}",
            "{\"schemaVersion\":1,\"type\":\"event\",\"step\":2,\"event\":\"START\","
                + "\"outcome\":\"NO_TIME\",\"state\":{\"door\":\"CLOSED\",\"heat\":\"OFF\","
                + "\"remaining\":0}}",
            "{\"schemaVersion\":1,\"type\":\"event\",\"step\":3,\"event\":\"ADD_TIME\","
                + "\"outcome\":\"ACCEPTED\",\"state\":{\"door\":\"CLOSED\",\"heat\":\"OFF\","
                + "\"remaining\":1}}",
            "{\"schemaVersion\":1,\"type\":\"end\",\"status\":\"NORMAL\",\"steps\":3}"),
        out.toString().lines().toList());
  }

  @Test
  void writesAbnormalTerminationWithEscapedReason() throws IOException {
    final var out = new StringWriter();
    final var initial = Transitions.initialState();
    try (final var writer = new TraceWriter(out, Mode.PARTIALLY_SAFE, true, initial)) {
      writer.record(Event.ADD_TIME, new Result(new State(Door.CLOSED, Heat.OFF, 1), Outcome.ACCEPTED));
      writer.closeAbnormally("Contract \"MW1\"\nfailed");
    }

    final var lines = out.toString().lines().toList();
    assertEquals(3, lines.size());
    assertEquals(
        "{\"schemaVersion\":1,\"type\":\"end\",\"status\":\"ABNORMAL\",\"steps\":1,"
            + "\"reason\":\"Contract \\\"MW1\\\"\\nfailed\"}",
        lines.getLast());
  }

  @Test
  void writeFailuresAreSurfacedVisibly() throws IOException {
    final var failingWriter = new Writer() {
      private boolean failNext;

      @Override
      public void write(final char[] cbuf, final int off, final int len) throws IOException {
        if (failNext) throw new IOException("disk full");
      }

      @Override
      public void flush() throws IOException {
        failNext = true;
      }

      @Override
      public void close() {}
    };

    final var writer = new TraceWriter(failingWriter, Mode.SAFE, false, Transitions.initialState());
    assertThrows(UncheckedIOException.class,
        () -> writer.record(Event.ADD_TIME,
            new Result(new State(Door.CLOSED, Heat.OFF, 1), Outcome.ACCEPTED)));
  }
}
