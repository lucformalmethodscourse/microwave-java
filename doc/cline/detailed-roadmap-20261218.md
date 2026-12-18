# Microwave Java evolution roadmap

Evolve one Java simulation throughout the textbook. Use Git tags for teaching milestones rather than maintaining separate introductory and instrumented applications. Use Python 3.13 here to test the installed application and in the separate `microwave-rv` project for offline PyContract analysis and independent measurement fixtures.

# 1. Where we stand

The existing implementation already provides a substantial foundation.

| Feature | Status |
|---|:---:|
| Java 25 and Gradle Kotlin DSL | ✅ |
| Immutable domain state | ✅ |
| Pure transition function | ✅ |
| Renamed pure core `Transitions`, with nested `Result`; `Controller` owns state and timing | ✅ |
| Explicit acceptance and rejection outcomes | ✅ |
| Unsafe implementation | ✅ |
| Safe implementation | ✅ |
| Manual ticking | ✅ |
| Autonomous ticking | ✅ |
| Direct installed launcher and immediate single-key input via JLine 4.7.1 FFM (replaces `stty`) | ✅ |
| Scripted execution through standard input | ✅ |
| SLF4J diagnostic logging | ✅ |
| Example-based JUnit tests | ✅ |
| Exhaustive one-step testing (1,794 pairs) | ✅ |
| Basic GitHub Actions CI | ✅ |
| Python redirected-input and pseudo-terminal suites for the installed launcher | Added in E1.1a–b |
| Partially safe implementation | ✅ |
| Property-based testing with jqwik | ✅ |
| Named, reproducible textbook scenarios | ✅ |
| Structured execution recording | ✅ |
| Executable design by contract | ✅ |
| Cross-representation correspondence documentation | ✅ |
| Chapter-oriented reading guide | ✅ |

E1.0 is complete at `f031b26`: Java 25, Gradle 9.3.0, JUnit Jupiter 5.11.4, SLF4J 2.0.17, and 13 passing Java tests, including the exhaustive 1,794-pair safe-mode check. Python 3.13 is the standard baseline for external acceptance and analysis tooling (`acceptance/.python-version` and `requires-python = ">=3.13"`). macOS pseudo-terminal checks verified immediate keys, ignored special keys, autonomous ticking, and restoration after normal exit or SIGINT. Redirected input remained line-based and warning-free. Linux interactive coverage is configured in CI but has not yet been verified; Windows interactive JLine remains unverified. Neither is a prerequisite for the remaining textbook work.

Keep [`Transitions`](../../src/main/java/microwave/Transitions.java) pure: it computes a `Result` (resulting state plus `Outcome`), with no contract, tracing, logging, terminal, or timing dependencies. [`Controller`](../../src/main/java/microwave/Controller.java) owns state, serializes requests and ticks, and schedules autonomous ticking. `Main` handles configuration and display; `TerminalInput` adapts keys or lines. Implementation mode, timer mode, trace recording, and contract checking are independent configuration choices.

# 2. Chapter-by-chapter assessment

| Chapter | Role of the microwave | Remaining Java work |
|---|---|---|
| 1. Overview | Introduce safety, liveness, and counterexamples | Reproducible demonstrations |
| 2. Software engineering | Requirements, implementation defects, evidence | Requirement traceability and non-vacuity |
| 3. Foundations | States, transitions, invariants, induction | Document abstraction and reachability |
| 4. Testing | Examples, exhaustive testing, black-box acceptance, generated histories | Complete (`TransitionProperties` and `demoFailingProperties`) |
| 5. Theorem proving | Prove safety of an abstract microwave | Document correspondence with Lean |
| 6. Specification | State constraints and permitted relationships | Little or no Java development |
| 7. Model checking | Safety, partial repairs, stuttering, fairness | Model correspondence with TLA+ (`--partially-safe` and scenarios complete) |
| 8. Runtime verification | Online contracts and offline monitoring | Complete in Java (`Contracts` + `--contracts` + `--trace`); offline PyContract in `microwave-rv` |
| 9. Synthesis | Compare different kinds of evidence | Evidence matrix and reproducible investigations |

The main implementation work is therefore concentrated in **Chapters 4, 7, and 8**.

# 3. E1.1 — Acceptance coverage, implementation variants, and scenarios

## E1.1a — Python CLI smoke and acceptance tests

Use [pytest and uv](../../acceptance/pyproject.toml) to run the installed launcher through redirected stdin. Check startup, line input, exit status, diagnostics, normal countdown, and the two interlock counterexamples without mirroring the Java transition function. A passing characterization test for an unsafe variant means the intended counterexample is reproducible, not that the safety requirement holds. Java remains responsible for unit and controller integration checks; the black-box suite observes stdout, stderr, and process exit status. Gradle builds the distribution; CI runs Python separately.

## E1.1b — Python pseudo-terminal regression tests

Check immediate keys, ignored escape sequences, autonomous ticking without keyboard input, and restoration on quit, raw Ctrl-C/Ctrl-D, and external SIGINT. Keep the suite separate from redirected tests, with bounded waits and cleanup. Run it in the Ubuntu CI job; macOS is supported locally, and Windows interactive validation is separate. These checks are not scheduler or real-time guarantees.

## E1.1c — Partially safe implementation and shared scenarios

## 3.1. Add the partially safe implementation

[`Transitions`](../../src/main/java/microwave/Transitions.java) now supports three configurations via two independent interlock flags (`guardStart` and `stopOnOpen`):

- `UNSAFE`
- `PARTIALLY_SAFE`
- `SAFE`

The [model checking chapter](https://github.com/lucformalmethodscourse/lucformalmethodscourse.github.io/blob/main/chapters/40-modelchecking.md) develops the model through an intermediate repair.

| Implementation | Guard Start | Stop heating upon opening |
|---|:---:|:---:|
| `UNSAFE` | No | No |
| `PARTIALLY_SAFE` | Yes | No |
| `SAFE` | Yes | Yes |

This corresponds to `ImplementStartSafety` and `ImplementOpenDoorSafety` in the [TLA+ specification](https://github.com/lucformalmethodscourse/microwave-tla/blob/main/Microwave.tla).

The command-line configurations are:

```sh
microwave-java
microwave-java --partially-safe
microwave-java --safe
```

All three are independently compatible with `--auto`, and conflicting implementation flags (`--safe --partially-safe`) are rejected with exit status 2. JUnit and Python acceptance tests confirm what the partial repair fixes and what it leaves broken.

The pedagogical benefit is substantial for a very small implementation cost.

### First counterexample: unsafe start

Press `o`, `a`, `s`.

| Implementation | Result |
|---|---|
| Unsafe | Violation |
| Partially safe | Rejected safely |
| Safe | Rejected safely |

### Second counterexample: unsafe opening

Press `a`, `s`, `o`.

| Implementation | Result |
|---|---|
| Unsafe | Violation |
| Partially safe | Violation |
| Safe | Heating stops |

This reproduces the exact instructional progression of the model checking chapter:

1. Find a counterexample.
2. Repair the apparent defect.
3. Discover that the repair is insufficient.
4. Repair the second defect.
5. Investigate whether the resulting model satisfies the requirement.

The partial implementation is particularly valuable because it prevents students from equating **fixing a counterexample with establishing a property**.

## 3.2. Establish named scenarios

`scenarios/` holds the deterministic plain-text fixtures for all distinct command sequences, shared by name and intended observation across representations rather than via a replay framework or duplicate transition rules. (`useful-heating` reuses `scenarios/nonprogress.txt` for a different investigative claim.)

| Scenario | Commands | Principal observation |
|---|---|---|
| `normal-countdown` | `a a s t t` | Heating completes normally |
| `unsafe-start` | `o a s` | Start safety |
| `unsafe-opening` | `a s o` | Opening safety |
| `pause-resume` | `a a s o c s t t` | Closing does not resume heating |
| `reset-running` | `a a s r` | Reset terminates heating |
| `rejected-start` | `s` | Positive time is required |
| `nonprogress` | `a s` | Outstanding shutoff obligation |
| `nonprogress-stuttering` | `a s c c c` | State-preserving actions while heating |
| `time-limit` | 100 add-time attempts | Boundary and rejection behavior |
| `useful-heating` | `a s` (reuses `nonprogress.txt`) | Positive witness for functionality |

Simple text files containing one command per line drive redirected execution:

```text
scenarios/
├── normal-countdown.txt
├── unsafe-start.txt
├── unsafe-opening.txt
├── pause-resume.txt
├── reset-running.txt
├── rejected-start.txt
├── nonprogress.txt
├── nonprogress-stuttering.txt
└── time-limit.txt
```

This would allow deterministic replay without additional Java machinery.

```sh
microwave-java --safe < scenarios/unsafe-opening.txt
```

Later:

```sh
microwave-java --trace unsafe.jsonl < scenarios/unsafe-opening.txt
```

The same scenario names could subsequently appear in the TLA+, Lean, and Python companion repositories, even though the concrete representation of the events differs.

# 4. E1.2 — Property-based testing with jqwik

**Principal beneficiary: [Chapter 4 — Testing](https://github.com/lucformalmethodscourse/lucformalmethodscourse.github.io/blob/main/chapters/30-testing.md).**

This is the largest remaining gap in the introductory testing story.

We have excellent example-based tests, and we already exhaustively investigate all valid safe states and individual events.

What we don't yet have is an investigation of **generated execution histories**.

## 4.1. Generate event sequences

I would initially keep jqwik usage very simple.

Generate finite lists drawn from our six-element event vocabulary:

```text
ADD_TIME
START
OPEN_DOOR
CLOSE_DOOR
RESET
TICK
```

Start from the actual initial state, execute each event, and inspect each resulting state.

No custom state-machine testing framework is necessary initially.

The existing pure transition function is already an ideal test subject.

## 4.2. Properties to investigate

| Property | Investigation |
|---|---|
| Door safety | Every observed state with an open door has heat off. |
| Positive heating time | Every running state has positive time. |
| Bounded time | Remaining time always stays within bounds. |
| Rejection preservation | Rejected events never change state. |
| Reset behavior | Reset always clears time and heat. |
| Opening safety | Opening always stops heating. |
| Closing behavior | Closing never initiates heating. |
| Countdown progress | Sufficient consecutive ticks complete an uninterrupted countdown. |
| Functional usefulness | Valid starts actually initiate heating. |

I would explicitly distinguish two categories:

- Properties expected of **all implementation variants**.
- Properties expected of the **intended specification**, which faulty variants violate.

In particular, our door-safety property should not consult the implementation mode before deciding whether to check the requirement.

## 4.3. Counterexample shrinking

This is probably the most valuable new demonstration for Chapter 4.

Suppose generated testing discovers a long history containing a violation:

```text
RESET
ADD_TIME
CLOSE_DOOR
ADD_TIME
START
TICK
OPEN_DOOR
RESET
...
```

The property-based testing framework may shrink it to a history such as:

```text
ADD_TIME
START
OPEN_DOOR
```

That is recognizable as the same counterexample we subsequently investigate using TLC.

We should not promise a particular minimal result from shrinking, but the connection is excellent.

| Technique | How it discovers the problem |
|---|---|
| Interactive exploration | Human-selected history |
| JUnit | Explicitly constructed history |
| jqwik | Generated and shrunk history |
| TLC | Exploration of permitted behaviors |
| valid8j | Execution-time contract violation |
| PyContract | Replay of recorded observations |

## 4.4. Why jqwik when we already have exhaustive testing?

This is itself an instructional opportunity.

For this particular finite transition system, our exhaustive one-step tests already provide exceptionally strong evidence about the pure transition function, assuming the checks adequately express the requirements.

Generated histories are not inherently stronger.

Instead, they teach different things:

- How violations arise from reachable histories.
- How to obtain human-readable counterexamples.
- How to test interactions across multiple operations.
- How to approach systems too large for exhaustive exploration.
- How testing a stateful controller differs from testing an isolated transition.

I would retain both techniques and explicitly compare them.

## 4.5. Keep CI green

We should distinguish ordinary regression properties from deliberately failing investigations.

| Test category | Normal CI |
|---|:---:|
| Correct implementation properties | Yes |
| Properties common to all variants | Yes |
| Regression tests confirming known counterexamples | Yes |
| Deliberately failing property discovery demonstrations | Separate invocation |

Students should be able to run an intentionally failing experiment without making the repository's ordinary build fail. Document a reproducible shrinking demo, but do not require one particular minimal history. The test oracles should express requirements independently of the eventual contract checker.

# 5. E1.3 — Structured execution recording

**Principal beneficiary: [Chapter 8 — Runtime Verification](https://github.com/lucformalmethodscourse/lucformalmethodscourse.github.io/blob/main/chapters/50-rtverification.md).**

This is the bridge to the Python runtime verification repository.

I reviewed the existing microwave replay example in Chapter 8 again. It currently uses six fixtures:

| Existing Chapter 8 fixture | Java application support |
|---|---|
| Normal countdown | Directly reproducible |
| Unsafe start | Directly reproducible |
| Unsafe opening | Directly reproducible |
| Nonprogress prefix | Directly reproducible |
| Healthy opening | Directly reproducible |
| Command/measurement disagreement | Requires an independent measurement fixture |

In other words, **five of the six existing investigations can already be driven by our Java implementation** once structured tracing is available.

## 5.1. Add optional JSON Lines recording

Proposed interface:

```sh
microwave-java --trace execution.jsonl
```

Or:

```sh
microwave-java --safe --auto --trace execution.jsonl
```

The trace should include:

- Schema version.
- Session configuration.
- Initial state.
- Monotonically increasing step numbers.
- Attempted event.
- Explicit outcome.
- Actual resulting state.
- Observation termination status.

I would keep the initial schema focused on deterministic event ordering. Timing information can be added when a specific timed requirement motivates it.

## 5.2. Preserve atomic observations

Each attempted domain event should generate exactly one coherent transition observation.

For example:

| Step | Event | Outcome | Door | Heat | Remaining |
|---:|---|---|---|---|---:|
| 0 | INIT | INITIAL | CLOSED | OFF | 0 |
| 1 | ADD_TIME | ACCEPTED | CLOSED | OFF | 1 |
| 2 | START | ACCEPTED | CLOSED | RUNNING | 1 |
| 3 | OPEN_DOOR | ACCEPTED | OPEN | OFF | 1 |

We must not record opening the door and stopping the heat as separate state observations if they constitute a single atomic transition.

Otherwise, the monitoring infrastructure itself could manufacture an apparent door-safety violation that never existed in the controller state.

That is directly relevant to the current Chapter 8 discussion of observation atomicity.

## 5.3. Preserve evidence of unsuccessful requests

Our trace must include:

- Rejected events.
- Accepted state-preserving events.
- Autonomous ticks.
- All actual state changes.

It should not simply capture console output.

Instrument serialized domain events at [`Controller.handle`](../../src/main/java/microwave/Controller.java), after state commit and before display filtering. Record exactly one ordered event record per attempt, including rejections, accepted no-ops, and autonomous ticks. Help, unknown inputs, and quit are not domain events. Define versioned initialization, event, and termination records; specify how readers distinguish an explicit normal or abnormal termination from an incomplete trace with no termination record. Verify deterministic manual histories, common event ordering for both tick sources, and visible trace-write failures. Recording is opt-in and independent of contracts.

## 5.4. Keep independent measurements separate

I would **not** initially introduce a simulated physical microwave actuator into the Java controller.

The current Chapter 8 investigation asks whether a correct controller command establishes that the appliance physically stopped heating.

The answer depends on independent observations.

Java traces represent commanded heat, not independent physical measurements. For the initial implementation, provide:

- Actual controller traces generated by Java.
- Separate synthetic measurement fixtures in `microwave-rv`.
- Offline PyContract replay experiments in `microwave-rv` comparing the two.

This keeps the distinction between command and measurement explicit without expanding the Java example into a physical appliance simulator.

# 6. E1.4 — Executable design by contract

**Also principally for Chapter 8.**

This would complete the online half of the runtime verification story.

## 6.1. Run the valid8j feasibility pilot

Before incorporating the library throughout the example, I would verify:

- Availability and compatibility with our Java 25 build.
- Integration with JUnit 5.
- Readable invariant violation diagnostics.
- Readable transition postcondition diagnostics.
- Predictable activation with the installed launcher (including whether JVM assertions are needed) and predictable unchecked execution.
- Correct behavior when violations occur in the autonomous timer.
- Reasonable implementation size.

Proceed to integration only if the pilot gives reliable activation and clear, student-readable diagnostics, including on the timer path. Otherwise record the findings and defer integration; E1.3 and offline replay do not depend on valid8j.

## 6.2. Introduce named contract predicates

I would organize the executable specifications around our existing requirement identifiers.

| ID | Contract |
|---|---|
| MW1 | `doorSafe` |
| MW2 | `heatingRequiresTime` |
| MW3 | `timeWithinBounds` |
| MW4 | `openingStopsHeating` |
| MW5 | `closingDoesNotStartHeating` |
| MW6 | `resetClearsTimeAndHeat` |
| MW7 | `tickDecrementsTime` |
| MW8 | `finalTickStopsHeating` |
| MW9 | `rejectionPreservesState` |
| MW10 | `validStartInitiatesHeating` |
| MW11 | `addTimeIncrementsTime` |

MW12 remains a temporal requirement and should not be misrepresented as an ordinary operation contract.

## 6.3. Make contract checking independent of implementation selection

The desired command-line interface becomes:

```sh
microwave-java --contracts
microwave-java --partially-safe --contracts
microwave-java --safe --contracts
```

And independently:

```sh
microwave-java --contracts --trace unsafe.jsonl
```

The same requirements should be evaluated against all three implementation variants. At the serialized controller boundary, record a committed transition before any fail-fast contract check so the faulty observation survives offline. A timer-triggered violation must be visible to the session rather than trapped in a scheduled task; stop further work and report failure at the application boundary. Define the failure diagnostic, process exit status, and, when tracing is enabled, abnormal termination record. Test both manual and timer-triggered failure paths.

This gives us a particularly nice demonstration:

| Investigation | Unsafe | Partially safe | Safe |
|---|:---:|:---:|:---:|
| Start with door open | Violation | Pass | Pass |
| Open door while heating | Violation | Violation | Pass |
| Normal countdown | Pass | Pass | Pass |
| Reset while heating | Pass | Pass | Pass |

## 6.4. Consider one additional deliberately faulty implementation

There is a fourth variant worth considering for the non-vacuity discussion in Chapters 1, 2, 6, and 7:

**A microwave that never starts heating.**

| Requirement | Result |
|---|---|
| Door safety | Satisfied |
| Heating requires positive time | Satisfied |
| Heating eventually stops | Vacuously satisfied |
| Valid start initiates heating | Violated |

This exposes the difference between safety and functional correctness exceptionally well.

However, I would initially introduce this as a controlled test fixture or classroom mutation rather than necessarily adding another permanent command-line flag.

We want a small microwave controller, not an extensible fault-injection framework.

# 7. Supporting Chapters 3, 5, 6, and 7 without unnecessary implementation work

I don't think each formal representation requires new Java functionality.

What these chapters primarily need is a **documented correspondence between representations**.

## 7.1. Chapters 3 and 5 — Foundations and theorem proving

The [Lean example in Chapter 5](https://github.com/lucformalmethodscourse/lucformalmethodscourse.github.io/blob/main/chapters/32-theoremproving.md) uses a timer-free abstraction.

We should document the projection:

\[
\alpha(d,h,t) = (d,h)
\]

The Java implementation contains more information than is necessary to express door safety.

| Java observation | Abstract Lean observation |
|---|---|
| Door closed, heat off, time 0 | Closed, off |
| Door closed, heat off, time 42 | Closed, off |
| Door closed, heat running, time 12 | Closed, heating |
| Door open, heat off, time 17 | Open, off |

Several distinct concrete states represent the same abstract state.

Some concrete transitions, such as adding time or an intermediate countdown tick, leave the abstract state unchanged.

This provides a very natural introduction to:

- Abstraction functions.
- Representable versus reachable states.
- Stuttering under abstraction.
- Correspondence between concrete and abstract transitions.
- The limits of transferring a model proof to an implementation.

A short document and perhaps a few illustrative tests should be sufficient. We do not need a Lean integration library or generated Java code.

## 7.2. Chapter 6 — Alloy

The current [specification chapter](https://github.com/lucformalmethodscourse/lucformalmethodscourse.github.io/blob/main/chapters/35-specification.md) primarily uses other examples for relational modeling.

I would not force the microwave into a major role here.

There are useful optional investigations:

- Valid combinations of door, heat, and time.
- Unsafe but structurally representable states.
- State constraints versus reachability.
- Relationships between controller commands, sensors, and actuators.

These belong principally in `microwave-alloy`, if we develop it.

**No immediate Java changes are needed.**

## 7.3. Chapter 7 — TLA+

Apart from adding the partially safe configuration, we need to document a handful of deliberate differences.

| Aspect | Java | Current TLA+ model |
|---|---|---|
| Initial door | Closed | Open or closed |
| Maximum time | 99 | 60 |
| Heat vocabulary | `Heat` | `radiation` |
| Add time | `ADD_TIME` | `IncTime` |
| Reset | `RESET` | `Cancel` |
| Disabled action | Explicit rejection and unchanged state | Action guard is false |
| Manual ticking | Environment supplies ticks | No tick fairness required |
| Autonomous ticking | Scheduled internal events | Weak fairness in `FairSpec` |

I would not require literal equality between the implementations and models.

Instead, I would teach students to understand which differences matter for which claims.

For example, the time limit difference is irrelevant to the two three-event door-safety counterexamples but relevant when replaying boundary-condition histories.

Similarly, a rejected Java request leaves the state unchanged, but its explicit rejection outcome has no corresponding observation in our current TLA+ state variables.

That distinction alone is worth documenting.

# 8. E1.5 — Consolidation and textbook-facing documentation

Once the implementation work is complete, I would add a deliberately small amount of supporting documentation.

## 8.1. Reading guide

| Topic | Start here |
|---|---|
| Interactive investigation | `README.md` |
| Requirements & evidence matrix | [`doc/requirements.md`](../requirements.md) |
| Model correspondence (Lean, Alloy, TLA+) | [`doc/correspondence.md`](../correspondence.md) |
| State-transition systems | `Transitions.java` |
| Example-based and exhaustive testing | `TransitionsTest.java` |
| User-visible acceptance and terminal behavior | `acceptance/` |
| Property-based testing | `TransitionProperties.java` |
| Stateful execution | `Controller.java` |
| Executable specifications | `Contracts.java` |
| Observations and runtime verification | `TraceWriter.java`, [`doc/traces.md`](../traces.md) |
| Reproducible investigations | `scenarios/` |

This supports our earlier decision to keep the implementation in one repository while allowing students to engage with different subsets of it.

## 8.2. Requirements-to-evidence matrix

I would make this a central deliverable rather than an afterthought.

For example:

| Requirement | JUnit | jqwik | DbC | Lean | TLC | PyContract |
|---|:---:|:---:|:---:|:---:|:---:|:---:|
| MW1 Door safety | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| MW2 Positive heating time | ✓ | ✓ | ✓ | — | ✓ | ✓ |
| MW4 Opening stops heating | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ |
| MW9 Rejection preserves state | ✓ | ✓ | ✓ | — | — | ✓ |
| MW10 Valid start initiates heating | ✓ | ✓ | ✓ | Witness | Witness | ✓ |
| MW12 Eventual shutoff | Examples | Bounded | — | — | Fairness | Obligations |

This would be a **target coverage matrix**, not a claim that all of these investigations are already implemented.

In the delivered matrix, link to actual checks or artifacts and label planned, obtained, and out-of-scope evidence. Include black-box checks where the requirement is observable through the CLI. A successful generated test, a reachability witness, an invariant proof, and a pending monitor obligation do not establish the same thing. In particular, ending a `nonprogress` script while heating does not establish an infinite liveness violation.

## 8.3. Reproducibility

Finally:

- Stable requirement identifiers.
- Stable scenario names.
- Documented command-line options.
- Documented trace schema.
- Representative traces.
- Reproducible deliberately failing experiments.
- CI coverage of ordinary verification tasks.
- Tagged pedagogical milestones.
- A stable revision for textbook references.

# 9. What the finished Java repository might look like

Even after all these additions, I think we can retain a remarkably small project.

```text
microwave-java/
├── .github/workflows/
│   └── gradle.yml
├── README.md
├── LICENSE
├── build.gradle.kts
├── settings.gradle.kts
├── gradlew
├── gradlew.bat
├── gradle/wrapper/
├── acceptance/
│   ├── pyproject.toml
│   ├── uv.lock
│   ├── conftest.py
│   ├── test_cli.py
│   └── test_terminal.py
├── doc/
│   ├── cline/detailed-roadmap-20261218.md
│   ├── requirements.md
│   ├── correspondence.md
│   └── traces.md
├── scenarios/
│   ├── normal-countdown.txt
│   ├── unsafe-start.txt
│   ├── unsafe-opening.txt
│   ├── pause-resume.txt
│   └── ...
└── src/
    ├── main/java/microwave/
    │   ├── Transitions.java
    │   ├── Controller.java
    │   ├── Main.java
    │   ├── TerminalInput.java
    │   ├── Contracts.java
    │   └── TraceWriter.java
    └── test/java/microwave/
        ├── TransitionsTest.java
        ├── TransitionProperties.java
        ├── ControllerTest.java
        ├── ContractsTest.java
        └── TraceWriterTest.java
```

Only **two additional production Java files** beyond what we currently have.

The functional core should remain very close to its present size.

# 10. What I would explicitly defer or drop

| Feature | Recommendation |
|---|---|
| JLine 4.7.1 FFM | Adopted; replaces the hand-written `stty` adapter |
| TamboUI full-screen interface | Defer until there is a concrete teaching benefit |
| Additional application frameworks | Avoid |
| OpenJML | Drop from the current roadmap |
| Physical actuator simulation | Defer |
| Live Python monitoring | Defer until offline replay is established |
| Timed trace instrumentation | Add when a timed property requires it |
| Multiple Gradle modules | Avoid |
| Separate introductory implementation | Avoid |
| Automatic Java-to-TLA+ translation | Avoid |
| Automatic Lean-to-Java extraction | Avoid |
| Generic fault-injection architecture | Avoid |

I particularly think that our current console interaction has reduced the urgency of TamboUI. Immediate single-key commands already give us the responsiveness that motivated that investigation.

A richer TUI would be pleasant, but it would unlock comparatively little additional formal methods content.

# 11. Recommended development order

I would proceed in this order:

| Phase | Deliverable | Chapters supported | Status / effort |
|---|---|---|---|
| E1.0 | Current executable controller | 1–4, 7 | ✅ Complete |
| E1.1a | Python smoke and CLI acceptance tests | 2, 4 | Implemented; passed locally on macOS |
| E1.1b | Python pseudo-terminal regression tests | 2, 4 | Implemented; passed locally on macOS; Ubuntu CI pending |
| E1.1c | Partially safe variant and completed shared scenario catalog | 1, 2, 4, 7 | ✅ Complete (passed locally on macOS; Ubuntu CI pending) |
| E1.2 | jqwik generated histories and shrinking | 4 | ✅ Complete (normal CI green; `demoFailingProperties` shrinks `UNSAFE` and `PARTIALLY_SAFE`) |
| E1.3 | JSON Lines execution recording | 8 | ✅ Complete (`TraceWriter`, `--trace <file>`, JUnit & CLI acceptance tests) |
| E1.4 | valid8j pilot and executable contracts | 8 | ✅ Complete (`valid8j 2.1.7` pilot passed on JDK 25; `Contracts`, `--contracts`, timer propagation, exit code 3) |
| E1.5 | Correspondence, reading guide, evidence matrix | 3, 5, 6, 7, 9 | ✅ Complete (`doc/{requirements,correspondence,traces}.md`, reading guide in `README.md`) |
| E2 | Offline PyContract replay and independent measurement fixtures | 8, 9 | ✅ Complete (housed in [`rv/`](../../rv/) for single-repo coherence and low cognitive load) |

I would make E1.3 and E1.4 independent enough that difficulties adopting valid8j would not delay the offline runtime verification work.

---

# One counterexample across the textbook

After E1.1c, follow the same three-event history—

```text
ADD_TIME → START → OPEN_DOOR
```

—through all the pertinent chapters:

| Investigation | What the student learns |
|---|---|
| Interactive execution | The defect is observable. |
| Python acceptance test | The packaged application's displayed behavior matches the intended teaching variant. |
| JUnit regression test | The defect is reproducible. |
| jqwik | The defect is discoverable through generated histories. |
| Mathematical induction | A correct transition must preserve the invariant. |
| Lean | The abstract preservation argument can be mechanically checked. |
| TLC | The defective transition admits a reachable counterexample. |
| valid8j | The violation can be detected during execution. |
| PyContract | The violation can be detected from recorded evidence. |
| Synthesis | Each result has a different evidential scope. |
