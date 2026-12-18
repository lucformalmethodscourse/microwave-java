# Execution trace schema and observation semantics

When invoked with `--trace <file>`, [`TraceWriter`](../src/main/java/microwave/TraceWriter.java)
writes one JSON object per line (JSON Lines, UTF-8) for offline runtime
verification in [`rv/`](../rv/).

## Schema (`schemaVersion: 1`)

1. **Initialization record (`type: "init"`):** Written once before any events.
   ```json
   {"schemaVersion":1,"type":"init","mode":"SAFE","autonomous":false,"initial":{"door":"CLOSED","heat":"OFF","remaining":0}}
   ```
2. **Event record (`type: "event"`):** Written once per attempted domain event,
   with monotonically increasing `step` starting at `1`.
   ```json
   {"schemaVersion":1,"type":"event","step":1,"event":"ADD_TIME","outcome":"ACCEPTED","state":{"door":"CLOSED","heat":"OFF","remaining":1}}
   ```
3. **Termination record (`type: "end"`):** Written on clean shutdown (`status: "NORMAL"`)
   or abnormal termination (`status: "ABNORMAL"` with JSON-escaped `reason`).
   ```json
   {"schemaVersion":1,"type":"end","status":"NORMAL","steps":3}
   ```
   A trace file lacking a final `"type":"end"` record indicates an interrupted or
   truncated observation rather than a normal session end.

## Observation boundaries

[`Controller.handle`](../src/main/java/microwave/Controller.java) serializes
manual console requests and autonomous timer ticks under a single lock and
instruments each attempt in strict order:

1. Compute `Transitions.step(before, event, mode)` and commit `state` if changed.
2. Record the committed observation via `TraceWriter.Sink` (and flush immediately).
3. Evaluate runtime contracts (`--contracts`), if enabled.
4. Update the autonomous timer and emit console output (`Main::report`) only if
   the state changed or the request was rejected.

### Consequences for monitors
- **Atomic transitions:** `OPEN_DOOR` in `SAFE` mode updates both `door` and
  `heat` in a single record—observation never splits them into an apparent
  intermediate door-open-while-heating state.
- **No-ops and rejections preserved:** Accepted state-preserving events (e.g.,
  `CLOSE_DOOR` when already closed) and rejections (e.g., `START` with
  `NO_TIME` or `DOOR_OPEN`) are recorded even when console display filtering
  suppresses no-ops.
- **Domain events only:** Console-only inputs (`h` help, `q` quit, blank lines,
  unknown commands) do not reach `Controller.handle` and are not recorded.
- **Faulty transitions survive `--contracts`:** Because tracing precedes
  contract checking, a violation in `--partially-safe --contracts --trace`
  records the offending `event` before writing `"status":"ABNORMAL"`.

## Example: `unsafe-opening.txt` (`a`, `s`, `o`)

With `--partially-safe --contracts --trace`:

```json
{"schemaVersion":1,"type":"init","mode":"PARTIALLY_SAFE","autonomous":false,"initial":{"door":"CLOSED","heat":"OFF","remaining":0}}
{"schemaVersion":1,"type":"event","step":1,"event":"ADD_TIME","outcome":"ACCEPTED","state":{"door":"CLOSED","heat":"OFF","remaining":1}}
{"schemaVersion":1,"type":"event","step":2,"event":"START","outcome":"ACCEPTED","state":{"door":"CLOSED","heat":"RUNNING","remaining":1}}
{"schemaVersion":1,"type":"event","step":3,"event":"OPEN_DOOR","outcome":"ACCEPTED","state":{"door":"OPEN","heat":"RUNNING","remaining":1}}
{"schemaVersion":1,"type":"end","status":"ABNORMAL","steps":3,"reason":"...MW1:doorSafe..."}
```
