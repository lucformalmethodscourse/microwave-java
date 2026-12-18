# Microwave controller

A Java 25 console simulation of the TLA+ microwave model. It models the
**heat command**; it does not control or measure a physical oven. The Java version
selects the closed-door initial state and raises the model's time limit from 60
to 99 seconds. Initially heat is off and time is zero.

## Run and test

Use JDK 25. Build the launcher with the included Gradle wrapper, then run the
application directly—Gradle does not stay in the loop. Re-run `installDist`
after changing the source.

```sh
./gradlew installDist
./build/install/microwave-java/bin/microwave-java                    # unsafe, manual ticks
./build/install/microwave-java/bin/microwave-java --partially-safe   # start guarded only
./build/install/microwave-java/bin/microwave-java --safe             # safe, manual ticks
./build/install/microwave-java/bin/microwave-java --safe --auto      # safe, autonomous ticks
./build/install/microwave-java/bin/microwave-java --contracts        # enable MW1–MW11 contracts
./build/install/microwave-java/bin/microwave-java --trace out.jsonl  # record JSON Lines trace
./gradlew test
```

On Windows, use `gradlew.bat installDist` and
`build\install\microwave-java\bin\microwave-java.bat`.

By default, the simulation disables both door interlocks: heating can start
with the door open and opening the door does not stop heating. Use
`--partially-safe` to guard `Start` while leaving `Open door` defective, or
`--safe` to enable both interlocks. `--safe` and `--partially-safe` cannot be
combined. The startup banner reports the selected mode, and `--auto` works
independently of all three safety modes.

In a terminal supported by JLine, press a command key and it takes effect
immediately, without Enter. The installed launcher configures native access
for JLine's FFM terminal provider. With redirected input or an unsupported
console, enter one command per line. The help header tells you which mode is
active. Commands are case-insensitive.
The console shows the initial state, each changed state, and an
explanation for each rejected request. An accepted request that changes nothing
does not print the state again.

| Key | Event | Behavior |
| --- | --- | --- |
| `a` | Add time (`IncTime`) | Adds one second if heat is off and time is below 99. The door may be open. |
| `s` | Start | Starts heating if heat is off and time is positive. With `--partially-safe` or `--safe`, the door must also be closed. |
| `o` | Open door | Opens the door and preserves the remaining time. Only `--safe` stops heating. |
| `c` | Close door | Closes the door without changing heat or time. |
| `r` | Reset (`Cancel`) | Stops heating and clears the time without moving the door. |
| `t` | Tick (manual only) | Subtracts one second while heating. The final tick also stops heating. |
| `h` | Help | Shows available commands. |
| `q` | Quit | Ends the session; EOF also quits. |

For a reproducible comparison across all three variants, run the two
counterexample scenarios with default, `--partially-safe`, and `--safe`:

```sh
./build/install/microwave-java/bin/microwave-java < scenarios/unsafe-start.txt
./build/install/microwave-java/bin/microwave-java --partially-safe < scenarios/unsafe-start.txt
./build/install/microwave-java/bin/microwave-java --safe < scenarios/unsafe-opening.txt
```

`--partially-safe` stops `unsafe-start.txt`, yet still leaves heat running on
`unsafe-opening.txt`. Only `--safe` stops heat when the door opens.

In manual mode, heating can persist indefinitely if no ticks are supplied. In
autonomous mode, the first tick is scheduled one second after starting, with
another scheduled after each tick that leaves heating on. Reset cancels the
pending tick, as does opening the door in `--safe` mode; restarting begins a
fresh interval. Tick delivery depends on the scheduler and is not a real-time
guarantee. Timer output may appear while you are typing a command.

## Black-box acceptance tests

The Python tests run the installed launcher as a subprocess. They check what a
user can observe through input, output, and exit status, without calling Java
classes or reimplementing the transition rules. The deliberately unsafe cases
confirm that the documented counterexamples are still reproducible; they are
not safety checks that the unsafe implementation is expected to pass.

With `uv` installed, run from the repository root:

```sh
./gradlew installDist
uv run --project acceptance --locked --python 3.13 pytest acceptance
```

Select `acceptance/test_cli.py` for redirected input only, or
`acceptance/test_terminal.py` for the macOS/Linux pseudo-terminal checks. On
Windows, use `gradlew.bat installDist`; the terminal suite is Unix-only. Python
is not needed to build or run the Java application or its JUnit tests.

The redirected tests reuse [plain-text scenarios](scenarios/) (`normal-countdown`,
`unsafe-start`, `unsafe-opening`, `pause-resume`, `reset-running`,
`rejected-start`, `nonprogress`, `nonprogress-stuttering`, and `time-limit`;
`useful-heating` reuses `nonprogress.txt`). You can run them by hand, too:

```sh
./build/install/microwave-java/bin/microwave-java --safe < scenarios/unsafe-opening.txt
```

## Exit codes

| Code | Meaning |
|---:|---|
| `0` | Normal session termination (quit or EOF) |
| `1` | I/O or session error (e.g., unwritable `--trace` file) |
| `2` | Invalid or conflicting CLI flags |
| `3` | Runtime contract violation (`--contracts`) |

## Reading guide

| Topic / Chapters | Start here |
|---|---|
| Interactive exploration (Ch. 1–2) | [`README.md`](README.md), [`scenarios/`](scenarios/) |
| Requirements & evidence matrix (Ch. 2, 9) | [`doc/requirements.md`](doc/requirements.md) |
| State-transition system (Ch. 3) | [`Transitions.java`](src/main/java/microwave/Transitions.java) |
| Example, exhaustive, & jqwik testing (Ch. 4) | [`TransitionsTest.java`](src/test/java/microwave/TransitionsTest.java), [`TransitionProperties.java`](src/test/java/microwave/TransitionProperties.java) |
| Black-box & terminal acceptance (Ch. 2, 4) | [`acceptance/`](acceptance/) |
| Model correspondence: Lean, Alloy, TLA+ (Ch. 3, 5–7) | [`doc/correspondence.md`](doc/correspondence.md) |
| Stateful controller & scheduling (Ch. 7–8) | [`Controller.java`](src/main/java/microwave/Controller.java), [`ControllerTest.java`](src/test/java/microwave/ControllerTest.java) |
| Online design by contract (Ch. 8) | [`Contracts.java`](src/main/java/microwave/Contracts.java), [`ContractsTest.java`](src/test/java/microwave/ContractsTest.java) |
| Execution traces & observation semantics (Ch. 8) | [`TraceWriter.java`](src/main/java/microwave/TraceWriter.java), [`doc/traces.md`](doc/traces.md) |
| Offline runtime verification with PyContract (Ch. 8) | [`rv/`](rv/) (`monitors.py`, `replay.py`, `fixtures/`) |

## Offline runtime verification (PyContract)

[`rv/`](rv/) replays recorded `schemaVersion: 1` JSON Lines traces and
synthetic command-vs.-measurement fixtures using PyContract (`pyrv/pycontract`):

```sh
./gradlew installDist
uv run --project rv --locked --python 3.13 pytest rv
uv run --project rv --locked --python 3.13 python rv/replay.py --samples rv/fixtures/command-measurement-disagreement.jsonl
```

## Code and evidence

- `Transitions` is the functional core: immutable state, explicit outcomes, and a
  pure `step` function. `Controller` serializes console requests and timer ticks.
  `TerminalInput` handles keystrokes or lines; `Main` prints the actual state.
- `--contracts` checks `MW1`–`MW11` at runtime via `Contracts` (using valid8j)
  across any safety or timer mode, without modifying `Transitions`. When used
  with `--trace`, the committed transition is recorded before the contract
  fails, and the session exits with code `3` and an `ABNORMAL` trace end record.
  (`MW12` is temporal liveness and not an operation contract.)
- `--trace <file>` records versioned JSON Lines execution evidence (`init`,
  ordered `event` records including rejections, accepted no-ops, and autonomous
  ticks, plus `end` with `NORMAL` or `ABNORMAL` status). Traces record commanded
  heat from the controller, not independent physical measurements.
- SLF4J with `slf4j-simple` logs each attempted event and its before/after state
  at `DEBUG` on stderr when enabled. These are diagnostics, not a verification trace.
- JUnit examples cover all three modes (`UNSAFE`, `PARTIALLY_SAFE`, and `SAFE`).
  An exhaustive test checks all 299 safe states against all six events (1,794
  pairs), including invariants, event effects, and preservation on rejection.
  These one-step checks do not prove scheduler progress.
- `TransitionProperties` uses jqwik to check generated event histories across all
  three modes (common invariants, transition laws, bounded countdown progress,
  and `SAFE` door safety). Deliberately failing shrinking demos for `UNSAFE`
  and `PARTIALLY_SAFE` are excluded from `./gradlew test` and can be run
  explicitly with `./gradlew demoFailingProperties`.

| ID | Requirement (`--safe` enforces the door-safety requirements) |
| --- | --- |
| MW1–MW3 | Heat is off when the door is open; running heat requires positive time; time stays in 0–99. |
| MW4–MW6 | Opening stops heat and preserves time; closing never starts heat; reset stops heat and clears time without moving the door. |
| MW7–MW8 | Each accepted tick subtracts one second; the final tick also stops heat. |
| MW9 | A rejection preserves the entire state. |
| MW10–MW11 | An enabled start starts heating; an accepted add-time event adds one second. |
| MW12 | Heating eventually stops, assuming sufficient timer progress. |