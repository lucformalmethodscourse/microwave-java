# Requirements, scenarios, and evidence

This document defines the microwave controller's requirements (`MW1`–`MW12`), its
three implementation variants, the shared scenario catalog, and the current
evidence matrix.

## Requirements (`MW1`–`MW12`)

| ID | Category | Requirement |
|---|---|---|
| **MW1** | State invariant | When the door is `OPEN`, heat is `OFF` (`heat == OFF \|\| door == CLOSED`). |
| **MW2** | State invariant | Running heat requires positive remaining time (`heat == OFF \|\| remaining > 0`). |
| **MW3** | State invariant | Remaining time stays within `0..99` (`MAX_TIME = 99`). |
| **MW4** | Transition | `OPEN_DOOR` sets `door = OPEN`, sets `heat = OFF`, and preserves `remaining`. |
| **MW5** | Transition | `CLOSE_DOOR` sets `door = CLOSED` without changing `heat` or `remaining`. |
| **MW6** | Transition | `RESET` sets `heat = OFF` and `remaining = 0` without changing `door`. |
| **MW7** | Transition | An accepted `TICK` decrements `remaining` by 1. |
| **MW8** | Transition | An accepted `TICK` from `remaining == 1` sets `heat = OFF` atomically. |
| **MW9** | Transition | Any rejected event (`outcome != ACCEPTED`) preserves the entire state. |
| **MW10** | Transition | `START` from `CLOSED`, `OFF`, `remaining > 0` is `ACCEPTED` and sets `heat = RUNNING`. |
| **MW11** | Transition | `ADD_TIME` from `OFF`, `remaining < 99` is `ACCEPTED` and increments `remaining` by 1. |
| **MW12** | Temporal liveness | Whenever heating starts, heating eventually stops (assuming sufficient timer progress). |

> `MW1`–`MW11` are safety and single-step operation requirements; `MW12` is a
> temporal liveness property and cannot be checked as an ordinary operation
> postcondition.

## Implementation variants

[`Transitions.Mode`](../src/main/java/microwave/Transitions.java) exposes two
independent interlock flags matching `ImplementStartSafety` and
`ImplementOpenDoorSafety` in the TLA+ model:

| Variant | CLI flag | `guardStart` | `stopOnOpen` | Behavior |
|---|---|---:|---:|---|
| `UNSAFE` | *(default)* | No | No | Violates `MW1` on open-door `START` and `OPEN_DOOR` while heating. |
| `PARTIALLY_SAFE` | `--partially-safe` | Yes | No | Rejects open-door `START`, yet still violates `MW1`/`MW4` on `OPEN_DOOR` while heating. |
| `SAFE` | `--safe` | Yes | Yes | Enforces `MW1`–`MW11` across all reachable transitions. |

## Shared scenario catalog

Plain-text fixtures in [`scenarios/`](../scenarios/) use one command per line
and drive redirected CLI execution and [`acceptance/test_cli.py`](../acceptance/test_cli.py):

| Scenario | File | Commands | Principal observation |
|---|---|---|---|
| `normal-countdown` | [`normal-countdown.txt`](../scenarios/normal-countdown.txt) | `a a s t t` | Heating completes normally and stops at `0`. |
| `unsafe-start` | [`unsafe-start.txt`](../scenarios/unsafe-start.txt) | `o a s` | Exposes `UNSAFE` start defect; rejected by `PARTIALLY_SAFE` and `SAFE`. |
| `unsafe-opening` | [`unsafe-opening.txt`](../scenarios/unsafe-opening.txt) | `a s o` | Exposes `UNSAFE` and `PARTIALLY_SAFE` opening defect; stopped by `SAFE`. |
| `pause-resume` | [`pause-resume.txt`](../scenarios/pause-resume.txt) | `a a s o c s t t` | Closing does not resume heating without an explicit `START`. |
| `reset-running` | [`reset-running.txt`](../scenarios/reset-running.txt) | `a a s r` | `RESET` terminates heating and clears time. |
| `rejected-start` | [`rejected-start.txt`](../scenarios/rejected-start.txt) | `s` | `START` with `remaining == 0` is rejected (`NO_TIME`). |
| `nonprogress` | [`nonprogress.txt`](../scenarios/nonprogress.txt) | `a s` | Leaves an outstanding shutoff obligation when no ticks arrive. |
| `nonprogress-stuttering` | [`nonprogress-stuttering.txt`](../scenarios/nonprogress-stuttering.txt) | `a s c c c` | Accepted no-ops (`CLOSE_DOOR`) are recorded in `--trace` but suppressed on stdout. |
| `time-limit` | [`time-limit.txt`](../scenarios/time-limit.txt) | 100 × `a` | Reaches `MAX_TIME = 99` and rejects the 100th `ADD_TIME`. |
| `useful-heating` | *(reuses [`nonprogress.txt`](../scenarios/nonprogress.txt))* | `a s` | Positive witness for `MW10` (non-vacuity). |

## Requirements-to-evidence matrix

Legend: **Obtained** = verified in this repository; **External** = in companion
repositories/textbook chapters; **—** = not applicable / out of scope.

| ID | JUnit ([`TransitionsTest`](../src/test/java/microwave/TransitionsTest.java), [`ControllerTest`](../src/test/java/microwave/ControllerTest.java)) | jqwik ([`TransitionProperties`](../src/test/java/microwave/TransitionProperties.java)) | Acceptance ([`acceptance/`](../acceptance/)) | valid8j ([`Contracts`](../src/main/java/microwave/Contracts.java), [`ContractsTest`](../src/test/java/microwave/ContractsTest.java)) | PyContract ([`rv/`](../rv/)) | Lean / TLC *(External)* |
|---|---|---|---|---|---|---|
| **MW1** Door safety | **Obtained** (1,794 safe pairs + counterexamples) | **Obtained** (`SAFE` passes; `demoFailingProperties` shrinks `UNSAFE` & `PARTIALLY_SAFE`) | **Obtained** (`SAFE` CLI; counterexamples characterized) | **Obtained** (`MW1:doorSafe`) | **Obtained** (`DoorSafetyMonitor`, `TransitionMonitor`, measurement fixture) | Lean proof (Ch. 5); TLC invariant (Ch. 7) |
| **MW2** Positive time | **Obtained** (record + 1,794 pairs) | **Obtained** (all modes) | **Obtained** (observed states) | **Obtained** (`MW2:heatingRequiresTime`) | **Obtained** (`TransitionMonitor`) | TLC invariant (Ch. 7) |
| **MW3** Bounded time | **Obtained** (record + 1,794 pairs) | **Obtained** (all modes) | **Obtained** (`time-limit.txt`) | **Obtained** (`MW3:timeWithinBounds`) | **Obtained** (`TransitionMonitor`) | TLC invariant (Ch. 7) |
| **MW4** Opening stops heat | **Obtained** (1,794 safe pairs) | **Obtained** (`SAFE`) | **Obtained** (`unsafe-opening.txt`) | **Obtained** (`MW4:openingStopsHeating`) | **Obtained** (`TransitionMonitor`) | Lean proof (Ch. 5); TLC (Ch. 7) |
| **MW5** Closing behavior | **Obtained** (1,794 pairs) | **Obtained** (all modes) | **Obtained** (`pause-resume.txt`) | **Obtained** (`MW5:closingDoesNotStartHeating`) | **Obtained** (`TransitionMonitor`) | TLC (Ch. 7) |
| **MW6** Reset behavior | **Obtained** (1,794 pairs) | **Obtained** (all modes) | **Obtained** (`reset-running.txt`) | **Obtained** (`MW6:resetClearsTimeAndHeat`) | **Obtained** (`TransitionMonitor`) | TLC (Ch. 7) |
| **MW7** Tick decrements | **Obtained** (1,794 pairs) | **Obtained** (all modes) | **Obtained** (`normal-countdown.txt`) | **Obtained** (`MW7:tickDecrementsTime`) | **Obtained** (`TransitionMonitor`) | TLC (Ch. 7) |
| **MW8** Final tick stops | **Obtained** (1,794 pairs) | **Obtained** (all modes) | **Obtained** (`normal-countdown.txt`) | **Obtained** (`MW8:finalTickStopsHeating`) | **Obtained** (`TransitionMonitor`) | TLC (Ch. 7) |
| **MW9** Rejection preserves | **Obtained** (1,794 pairs) | **Obtained** (all modes) | **Obtained** (`rejected-start.txt`, `--trace`) | **Obtained** (`MW9:rejectionPreservesState`) | **Obtained** (`TransitionMonitor`) | — (TLA+ uses disabled guards) |
| **MW10** Valid start heats | **Obtained** (1,794 pairs) | **Obtained** (all modes) | **Obtained** (`normal-countdown.txt`) | **Obtained** (`MW10:validStartInitiatesHeating` + non-vacuity fixture) | **Obtained** (`TransitionMonitor`) | Lean & TLC witness |
| **MW11** Add time | **Obtained** (1,794 pairs) | **Obtained** (all modes) | **Obtained** (`time-limit.txt`) | **Obtained** (`MW11:addTimeIncrementsTime`) | **Obtained** (`TransitionMonitor`) | TLC (Ch. 7) |
| **MW12** Eventual shutoff | **Obtained** (autonomous countdown examples; *not* a fairness proof) | **Obtained** (bounded consecutive ticks) | **Obtained** (autonomous PTY countdown; *not* a real-time guarantee) | **—** (temporal property) | **Obtained** (`shutoff_status`: `fulfilled` vs. `pending`) | TLC `FairSpec` (Ch. 7) |

### Scope and limits of evidence
- **Testing vs. proof:** Passing `TransitionsTest` and `TransitionProperties` checks finite one-step pairs and bounded generated histories; it does not prove unbounded liveness (`MW12`).
- **Characterization vs. acceptance:** Passing tests for `UNSAFE` and `PARTIALLY_SAFE` confirms that the documented counterexamples remain reproducible, not that those variants satisfy `MW1`.
- **Finite traces vs. liveness:** Ending `nonprogress.txt` while heating leaves an open obligation at observation end; it does not establish an infinite liveness violation.
- **Commanded vs. physical heat:** Java contracts and traces observe controller-commanded heat, not independent physical actuator measurements.
