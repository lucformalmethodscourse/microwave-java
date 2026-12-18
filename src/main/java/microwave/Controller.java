package microwave;

import static java.util.concurrent.TimeUnit.SECONDS;

import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;
import microwave.Microwave.Event;
import microwave.Microwave.Heat;
import microwave.Microwave.Mode;
import microwave.Microwave.Outcome;
import microwave.Microwave.State;
import microwave.Microwave.Transition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Owns the current state and serializes requests, internal ticks, and their reports. */
final class Controller implements AutoCloseable {
  private static final Logger LOG = LoggerFactory.getLogger(Controller.class);

  private final Optional<ScheduledExecutorService> timer;
  private final Mode mode;
  private final Consumer<Transition> report;
  private State state = Microwave.initialState();
  private Optional<ScheduledFuture<?>> pendingTick = Optional.empty();
  private long tickGeneration;
  private boolean closed;

  /** Reports changes and rejections in event order. The reporter must not reenter the controller. */
  Controller(final Mode mode, final boolean autonomous, final Consumer<Transition> report) {
    timer = autonomous ? Optional.of(Executors.newSingleThreadScheduledExecutor()) : Optional.empty();
    this.mode = mode;
    this.report = report;
  }

  /** Steps the model atomically. The console decides whether to offer manual tick requests. */
  synchronized Transition handle(final Event event) {
    if (closed) throw new IllegalStateException("Controller is closed");

    final var before = state;
    final var result = Microwave.step(before, event, mode);
    final var after = result.state();
    final var changed = !before.equals(after);
    if (changed) state = after;
    LOG.debug("event={} outcome={} before={} after={}", event, result.outcome(), before, after);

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
      handle(Event.TICK);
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