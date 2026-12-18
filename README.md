# Microwave controller

A line-based Java 25 simulation of the safe TLA+ microwave model. It models the
**heat command**; it does not control or measure a physical oven. The Java version
selects the closed-door initial state and raises the model's time limit from 60
to 99 seconds. Initially heat is off and time is zero.

## Run and test

Use JDK 25. Build the launcher with the included Gradle wrapper, then run the
application directly—Gradle does not stay in the loop. Re-run `installDist`
after changing the source.

```sh
./gradlew installDist
./build/install/microwave-java/bin/microwave-java         # manual ticking (default)
./build/install/microwave-java/bin/microwave-java --auto  # autonomous ticking
./gradlew test
```

On Windows, use `gradlew.bat installDist` and
`build\install\microwave-java\bin\microwave-java.bat`.

In an interactive macOS or Linux terminal with `stty`, press a command key and
it takes effect immediately, without Enter. On Windows, in IDE consoles without
a terminal, or with redirected input, enter one command per line. The help
header tells you which mode is active. Commands are case-insensitive.
The console shows the initial state, each changed state, and an
explanation for each rejected request. An accepted request that changes nothing
does not print the state again.

| Key | Event | Behavior |
| --- | --- | --- |
| `a` | Add time (`IncTime`) | Adds one second if heat is off and time is below 99. The door may be open. |
| `s` | Start | Starts heating if the door is closed, heat is off, and time is positive. |
| `o` | Open door | Stops heating and preserves the remaining time. |
| `c` | Close door | Closes the door without restarting heating. |
| `r` | Reset (`Cancel`) | Stops heating and clears the time without moving the door. |
| `t` | Tick (manual only) | Subtracts one second while heating. The final tick also stops heating. |
| `h` | Help | Shows available commands. |
| `q` | Quit | Ends the session; EOF also quits. |

For a reproducible manual run, try `a`, `s`, `o`, `s`, `c`, `s`, `t`, `q`:

```sh
printf 'a\ns\no\ns\nc\ns\nt\nq\n' | ./build/install/microwave-java/bin/microwave-java
```

The second `s` is rejected because the door is open. Closing it just makes a
new start possible; the final tick brings the time to zero and turns heat off.

In manual mode, heating can persist indefinitely if no ticks are supplied. In
autonomous mode, the first tick is scheduled one second after starting, with
another scheduled after each tick that leaves heating on. Opening the door or
resetting cancels the pending tick; restarting begins a fresh interval. Tick
delivery depends on the scheduler and is not a real-time guarantee. Timer output
may appear while you are typing a command.

## Code and evidence

- `Microwave` is the functional core: immutable state, explicit outcomes, and a
  pure `step` function. `Controller` serializes console requests and timer ticks.
  `TerminalInput` handles keystrokes or lines; `Main` prints the actual state.
- SLF4J with `slf4j-simple` logs each attempted event and its before/after state
  at `DEBUG` on stderr when enabled. These are diagnostics, not a verification trace.
- JUnit examples cover typical histories. An exhaustive test checks all 299 valid
  states against all six events (1,794 pairs), including invariants, event effects,
  and preservation on rejection. These one-step checks do not prove scheduler progress.

| ID | Requirement |
| --- | --- |
| MW1–MW3 | Heat is off when the door is open; running heat requires positive time; time stays in 0–99. |
| MW4–MW6 | Opening stops heat and preserves time; closing never starts heat; reset stops heat and clears time without moving the door. |
| MW7–MW8 | Each accepted tick subtracts one second; the final tick also stops heat. |
| MW9 | A rejection preserves the entire state. |
| MW10–MW11 | An enabled start starts heating; an accepted add-time event adds one second. |
| MW12 | Heating eventually stops, assuming sufficient timer progress. |