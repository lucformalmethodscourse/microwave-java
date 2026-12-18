# Cross-representation correspondence

Rather than generating Java from formal models or embedding formal tools in the
build, `microwave-java` documents how the executable Java system corresponds to
the textbook's Lean, Alloy, and TLA+ representations.

## 1. Foundations and Lean abstraction (Chapters 3 & 5)

The Lean model in Chapter 5 abstracts away the countdown timer. The projection
from concrete Java states $(d, h, t)$ to abstract Lean states $(d, h)$ is:

$$\alpha(d, h, t) = (d, h)$$

| Java observation (`door`, `heat`, `remaining`) | Abstract Lean state |
|---|---|
| `(CLOSED, OFF, 0)` | `Closed, off` |
| `(CLOSED, OFF, 42)` | `Closed, off` |
| `(CLOSED, RUNNING, 12)` | `Closed, heating` |
| `(OPEN, OFF, 17)` | `Open, off` |

### Key consequences
- **Stuttering under abstraction:** Concrete transitions such as `ADD_TIME` or
  intermediate `TICK`s (`remaining > 1`) change `remaining` while leaving
  $\alpha(d, h, t)$ unchanged.
- **Representable vs. reachable states:** Ignoring `Mode`, raw combinations of
  `Door` (2) × `Heat` (2) × `0..99` (100) give **400** combinations.
  `Transitions.State` enforces `MW2` (`heat == RUNNING => remaining > 0`),
  leaving **398** structurally representable states: **299** satisfy `MW1` door
  safety (`299 × 6 = 1,794` safe one-step pairs in
  [`TransitionsTest`](../src/test/java/microwave/TransitionsTest.java)), and
  **99** are representable yet unsafe (`OPEN`, `RUNNING`, `1..99`), unreachable in
  `SAFE` mode from `initialState()`.
- **Proof transfer limits:** Proving `MW1` on the abstract timer-free transition
  system establishes door safety only insofar as the concrete implementation
  preserves the abstraction relation and does not violate `MW2`/`MW3` or
  concurrency invariants in [`Controller`](../src/main/java/microwave/Controller.java).

## 2. Alloy and state constraints (Chapter 6)

Alloy models static structural constraints and representable state relations
(e.g., valid `(door, heat, time)` combinations, unsafe-yet-representable states,
and relationships between controller commands, sensors, and physical actuators).
No Java changes are needed to support those relational investigations.

## 3. TLA+ specification (Chapter 7)

[`Transitions`](../src/main/java/microwave/Transitions.java) aligns directly
with `Microwave.tla` while retaining a few deliberate differences:

| Aspect | Java (`microwave-java`) | TLA+ (`Microwave.tla`) | Impact on claims |
|---|---|---|---|
| Safety variants | `Mode` (`guardStart`, `stopOnOpen`) | `ImplementStartSafety`, `ImplementOpenDoorSafety` | Direct 1-to-1 correspondence across all three modes. |
| Initial door | `CLOSED` (`initialState()`) | `OPEN` or `CLOSED` | Java avoids starting with an open door; `unsafe-start.txt` opens it explicitly. |
| Maximum time | `99` | `60` | Irrelevant to `o a s` and `a s o`; relevant to `time-limit.txt` boundary histories. |
| Vocabulary | `Heat`, `ADD_TIME`, `RESET` | `radiation`, `IncTime`, `Cancel` | Naming difference only. |
| Disabled actions | Explicit `Outcome` rejection (`MW9`), state unchanged | Action guard is `FALSE` | Java records explicit rejections in `--trace`; TLA+ omits disabled steps. |
| Ticking | Manual (`t`) or `--auto` 1s `ScheduledExecutorService` | `Tick` action; weak fairness in `FairSpec` | Java `--auto` uses best-effort scheduling, not a formal fairness guarantee. |

## 4. Runtime verification (Chapter 8)

Java contracts (`--contracts`) and JSON Lines traces (`--trace`) observe the
controller's **commanded heat**, not independent physical measurements.
Distinguishing controller commands from physical sensor/actuator observations
is handled offline in the separate `microwave-rv` Python repository.
