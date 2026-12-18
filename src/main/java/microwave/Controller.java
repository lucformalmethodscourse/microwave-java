package microwave;

import static java.util.concurrent.TimeUnit.SECONDS;

import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import microwave.Transitions.Event;
import microwave.Transitions.Heat;
import microwave.Transitions.Mode;
import microwave.Transitions.Outcome;
import microwave.Transitions.Result;
import microwave.Transitions.State;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Owns the current state and serializes requests, internal ticks, and their reports. */
final class Controller implements AutoCloseable {
  private static final Logger LOG = LoggerFactory.getLogger(Controller.class);

  private final Optional<ScheduledExecutorService> timer;
  private final Mode mode;
  private final Consumer<Result> report;
  private final TraceWriter.Sink trace;
  private final Contracts.Checker contracts;
  private final Consumer<Throwable> asyncFailure;
  private State state = Transitions.initialState();
  private Optional<ScheduledFuture<?>> pendingTick = Optional.empty();
  private long tickGeneration;
  private boolean closed;

  /** Reports changes and rejections in event order. The reporter must not reenter the controller. */
  Controller(final Mode mode, final boolean autonomous, final Consumer<Result> report) {
    this(mode, autonomous, report, (event, result) -> {});
  }

  /** Records every attempted event before display filtering. */
  Controller(
      final Mode mode,
      final boolean autonomous,
      final Consumer<Result> report,
      final TraceWriter.Sink trace) {
    this(mode, autonomous, report, trace, (before, event, result) -> {}, error -> {});
  }

  /** Evaluates optional runtime contracts after recording the committed transition. */
  Controller(
      final Mode mode,
      final boolean autonomous,
      final Consumer<Result> report,
      final TraceWriter.Sink trace,
      final Contracts.Checker contracts,
      final Consumer<Throwable> asyncFailure) {
    timer = autonomous ? Optional.of(Executors.newSingleThreadScheduledExecutor()) : Optional.empty();
    this.mode = mode;
    this.report = report;
    this.trace = trace;
    this.contracts = contracts;
    this.asyncFailure = asyncFailure;
  }

  /** Steps the model atomically. The console decides whether to offer manual tick requests. */
  synchronized Result handle(final Event event) {
    if (closed) throw new IllegalStateException("Controller is closed");

    final var before = state;
    final var result = Transitions.step(before, event, mode);
    final var after = result.state();
    final var changed = !before.equals(after);
    if (changed) state = after;
    LOG.debug("event={} outcome={} before={} after={}", event, result.outcome(), before, after);
    // Record committed evidence before fail-fast contract checks so violations survive offline.
    trace.record(event, result);
    contracts.check(before, event, result);

    if (after.heat() == Heat.OFF && before.heat() == Heat.RUNNING) {
      cancelTick();
    } else if (after.heat() == Heat.RUNNING && pendingTick.isEmpty()) {
      // Door changes that leave heat on must not delay a tick already scheduled.
      final var generation = tickGeneration;
      pendingTick = timer.map(executor -> executor.schedule(() -> tick(generation), 1, SECONDS));
    }
    if (changed || result.outcome() != Outcome.ACCEPTED) report.accept(result);
    return result;
  }

  /** Discards stale ticks after interruption without coupling the timer to door position. */
  private synchronized void tick(final long scheduledGeneration) {
    if (!closed && tickGeneration == scheduledGeneration) {
      pendingTick = Optional.empty();
      try {
        handle(Event.TICK);
      } catch (RuntimeException | AssertionError error) {
        close();
        asyncFailure.accept(error);
      }
    }
  }

  /** Cancels the outstanding wait without interrupting a callback already acquiring the lock. */
  private void cancelTick() {
    tickGeneration++;
    pendingTick.ifPresent(tick -> tick.cancel(false));
    pendingTick = Optional.empty();
  }

  /** Stops timer work on quit or EOF; no transitions are committed after closing. */
  @Override
  public synchronized void close() {
    closed = true;
    cancelTick();
    timer.ifPresent(ScheduledExecutorService::shutdownNow);
  }
}