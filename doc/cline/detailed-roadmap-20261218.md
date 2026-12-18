We're actually quite far along. Having reviewed the current Java implementation alongside the pertinent textbook chapters and the existing TLA+ model, I think we have **four substantive development increments remaining**, followed by a consolidation and documentation pass.

There is also one small enhancement I would now recommend that wasn't prominent in our previous roadmap: a **partially safe implementation**, corresponding directly to the intermediate TLA+ configuration.

# 1. Where we stand

The existing implementation already provides a substantial foundation.

| Feature | Status |
|---|:---:|
| Java 25 and Gradle Kotlin DSL | ✅ |
| Immutable domain state | ✅ |
| Pure transition function | ✅ |
| Explicit acceptance and rejection outcomes | ✅ |
| Unsafe implementation | ✅ |
| Safe implementation | ✅ |
| Manual ticking | ✅ |
| Autonomous ticking | ✅ |
| Immediate single-key console interaction | ✅ |
| Scripted execution through standard input | ✅ |
| SLF4J diagnostic logging | ✅ |
| Example-based JUnit tests | ✅ |
| Exhaustive one-step testing (1,794 pairs) | ✅ |
| Basic GitHub Actions CI | ✅ |
| Partially safe implementation | ⬜ |
| Property-based testing with jqwik | ⬜ |
| Named, reproducible textbook scenarios | ⬜ |
| Structured execution recording | ⬜ |
| Executable design by contract | ⬜ |
| Cross-representation correspondence documentation | ⬜ |
| Chapter-oriented reading guide | ⬜ |

I would consider the basic application functionality complete. The remaining work is predominantly about turning the application into a **teaching and verification artifact**.

# 2. Chapter-by-chapter assessment

| Chapter | Role of the microwave | Remaining Java work |
|---|---|---|
| 1. Overview | Introduce safety, liveness, and counterexamples | Reproducible demonstrations |
| 2. Software engineering | Requirements, implementation defects, evidence | Requirement traceability and non-vacuity |
| 3. Foundations | States, transitions, invariants, induction | Document abstraction and reachability |
| 4. Testing | Examples, exhaustive testing, generated histories | **jqwik properties and counterexample shrinking** |
| 5. Theorem proving | Prove safety of an abstract microwave | Document correspondence with Lean |
| 6. Specification | State constraints and permitted relationships | Little or no Java development |
| 7. Model checking | Safety, partial repairs, stuttering, fairness | **Partially safe implementation and shared scenarios** |
| 8. Runtime verification | Online contracts and offline monitoring | **valid8j and JSON Lines recording** |
| 9. Synthesis | Compare different kinds of evidence | Evidence matrix and reproducible investigations |

The main implementation work is therefore concentrated in **Chapters 4, 7, and 8**.

# 3. E1.1 — Complete the implementation variants and scenarios

## 3.1. Add the partially safe implementation

Our current [Microwave.java](/Users/laufer/Work/teaching/cs335/microwave-java/src/main/java/microwave/Microwave.java) supports two configurations:

- `UNSAFE`
- `SAFE`

But the [model checking chapter](/Users/laufer/Work/writing/lucformalmethodscourse/chapters/40-modelchecking.md) explicitly develops the model through an intermediate repair.

| Implementation | Guard Start | Stop heating upon opening |
|---|:---:|:---:|
| `UNSAFE` | No | No |
| `PARTIALLY_SAFE` | Yes | No |
| `SAFE` | Yes | Yes |

This corresponds exactly to the two independent safety flags in our [TLA+ specification](/Users/laufer/Work/teaching/cs335/microwave-tla/Microwave.tla).

I would offer the following command-line configurations:

```sh
microwave-java
microwave-java --partially-safe
microwave-java --safe
```

All three remain independently compatible with `--auto`.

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

I would introduce a small collection of deterministic scenarios shared conceptually across all representations.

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
| `useful-heating` | `a s` | Positive witness for functionality |

We already support piped input, so I don't think we need a dedicated scenario execution framework.

Simple text files containing one command per line would suffice initially.

For example, the eventual repository could contain:

```text
scenarios/
├── normal-countdown.txt
├── unsafe-start.txt
├── unsafe-opening.txt
├── pause-resume.txt
├── reset-running.txt
├── nonprogress.txt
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

**Principal beneficiary: [Chapter 4 — Testing](/Users/laufer/Work/writing/lucformalmethodscourse/chapters/30-testing.md).**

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

Students should be able to run an intentionally failing experiment without making the repository's ordinary build fail.

# 5. E1.3 — Structured execution recording

**Principal beneficiary: [Chapter 8 — Runtime Verification](/Users/laufer/Work/writing/lucformalmethodscourse/chapters/50-rtverification.md).**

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

Fortunately, [Controller.java](/Users/laufer/Work/teaching/cs335/microwave-java/src/main/java/microwave/Controller.java) already provides a natural instrumentation boundary before its display filtering.

## 5.4. Keep independent measurements separate

I would **not** initially introduce a simulated physical microwave actuator into the Java controller.

The current Chapter 8 investigation asks whether a correct controller command establishes that the appliance physically stopped heating.

The answer depends on independent observations.

For the initial implementation, we can provide:

- Actual controller traces generated by Java.
- Separate synthetic measurement fixtures supplied by the runtime verification repository.
- Replay experiments comparing the two.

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
- Predictable checked and unchecked execution.
- Correct behavior when violations occur in the autonomous timer.
- Reasonable implementation size.

The acceptance criterion should not merely be that the library works. It should be that using it improves the students' understanding of contracts.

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

The same requirements should be evaluated against all three implementation variants.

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

The existing [Lean example in Chapter 5](/Users/laufer/Work/writing/lucformalmethodscourse/chapters/32-theoremproving.md) uses a timer-free abstraction.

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

The current [specification chapter](/Users/laufer/Work/writing/lucformalmethodscourse/chapters/35-specification.md) primarily uses other examples for relational modeling.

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
| Interactive investigation | README |
| State-transition systems | `Microwave.java` |
| Example-based and exhaustive testing | `MicrowaveTest.java` |
| Property-based testing | `MicrowaveProperties.java` |
| Stateful execution | `Controller.java` |
| Executable specifications | `Contracts.java` |
| Observations and runtime verification | `TraceWriter.java` |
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

We should distinguish the nature and strength of the evidence behind each entry. A successful generated test, a reachability witness, an invariant proof, and a pending monitor obligation do not establish the same thing.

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
├── docs/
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
    │   ├── Microwave.java
    │   ├── Controller.java
    │   ├── Main.java
    │   ├── TerminalInput.java
    │   ├── Contracts.java
    │   └── TraceWriter.java
    └── test/java/microwave/
        ├── MicrowaveTest.java
        ├── MicrowaveProperties.java
        ├── ControllerTest.java
        ├── ContractsTest.java
        └── TraceWriterTest.java
```

Only **two additional production Java files** beyond what we currently have.

The functional core should remain very close to its present size.

# 10. What I would explicitly defer or drop

| Feature | Recommendation |
|---|---|
| TamboUI full-screen interface | Defer; current immediate-key console is already effective |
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

| Phase | Deliverable | Chapters supported | Effort |
|---|---|---|---|
| E1.0 | Current executable controller | 1–4, 7 | ✅ Complete |
| **E1.1** | Partially safe variant and shared scenarios | 1, 2, 7 | Small |
| **E1.2** | jqwik generated histories and shrinking | 4 | Medium |
| **E1.3** | JSON Lines execution recording | 8 | Medium |
| **E1.4** | valid8j pilot and executable contracts | 8 | Medium |
| **E1.5** | Correspondence, reading guide, evidence matrix | 3, 5, 6, 7, 9 | Small |
| E2 | Python/PyContract companion repository | 8, 9 | Separate project |

I would make E1.3 and E1.4 independent enough that difficulties adopting valid8j would not delay the offline runtime verification work.

---

# My recommendation

**Let's start with E1.1 — the partially safe implementation and shared scenarios.**

It is a small, immediately useful refinement that brings the executable application into closer correspondence with the existing textbook and TLA+ model.

It also establishes the counterexamples that will subsequently motivate the jqwik properties, executable contracts, and Python monitors.

Ultimately, I would like us to be able to follow the same three-event history—

```text
ADD_TIME → START → OPEN_DOOR
```

—through all the pertinent chapters:

| Investigation | What the student learns |
|---|---|
| Interactive execution | The defect is observable. |
| JUnit regression test | The defect is reproducible. |
| jqwik | The defect is discoverable through generated histories. |
| Mathematical induction | A correct transition must preserve the invariant. |
| Lean | The abstract preservation argument can be mechanically checked. |
| TLC | The defective transition admits a reachable counterexample. |
| valid8j | The violation can be detected during execution. |
| PyContract | The violation can be detected from recorded evidence. |
| Synthesis | Each result has a different evidential scope. |

That is an unusually coherent throughline for a formal methods textbook, and we're already well positioned to realize it.

No files have been modified.