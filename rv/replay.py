"""Replay Java schemaVersion 1 JSON Lines traces and measurement fixtures."""

import argparse
from dataclasses import dataclass
import json
from pathlib import Path
from typing import Any

from monitors import (
    DoorObservation,
    DoorSafetyMonitor,
    Sample,
    StateSnapshot,
    TransitionEvent,
    TransitionMonitor,
)


@dataclass(frozen=True)
class TraceVerdict:
    """Summary of offline PyContract monitoring over a recorded trace."""

    steps: int
    complete: bool
    end_status: str | None
    door_violation: bool
    transition_violation: bool
    shutoff_status: str


def _parse_state(raw: dict[str, Any]) -> StateSnapshot:
    return StateSnapshot(
        door=str(raw["door"]),
        heat=str(raw["heat"]),
        remaining=int(raw["remaining"]),
    )


def replay_java_trace(path: Path) -> TraceVerdict:
    """Replay a Java --trace JSON Lines file through DoorSafety and Transition monitors."""
    records = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line]
    if not records or records[0].get("type") != "init":
        raise ValueError(f"Expected initial record in {path}")
    if records[0].get("schemaVersion") != 1:
        raise ValueError(f"Unsupported schemaVersion: {records[0].get('schemaVersion')}")

    current = _parse_state(records[0]["initial"])
    door_monitor = DoorSafetyMonitor()
    transition_monitor = TransitionMonitor()
    saw_heat = current.heat == "RUNNING"
    pending = current.heat == "RUNNING"
    steps = 0
    end_status: str | None = None

    door_monitor.eval(DoorObservation(current.door == "OPEN", current.heat == "RUNNING"))

    for record in records[1:]:
        kind = record.get("type")
        if kind == "event":
            step = int(record["step"])
            if step != steps + 1:
                raise ValueError(f"Expected step {steps + 1}, got {step}")
            steps = step
            after = _parse_state(record["state"])
            transition_monitor.eval(
                TransitionEvent(
                    step=step,
                    event=str(record["event"]),
                    outcome=str(record["outcome"]),
                    before=current,
                    after=after,
                )
            )
            heating = after.heat == "RUNNING"
            door_monitor.eval(DoorObservation(after.door == "OPEN", heating))
            saw_heat |= heating
            pending = heating
            current = after
        elif kind == "end":
            end_status = str(record["status"])
            break
        else:
            raise ValueError(f"Unknown record type: {kind!r}")

    shutoff = "pending" if pending else ("fulfilled" if saw_heat else "not triggered")
    return TraceVerdict(
        steps=steps,
        complete=end_status is not None,
        end_status=end_status,
        door_violation=door_monitor.errors_found(),
        transition_violation=transition_monitor.errors_found(),
        shutoff_status=shutoff,
    )


def replay_samples(path: Path, *, independent: bool) -> tuple[bool, str]:
    """Replay a synthetic fixture choosing either commanded or measured heat."""
    monitor = DoorSafetyMonitor()
    saw_heat = False
    pending = False
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line:
            continue
        raw = json.loads(line)
        sample = Sample(
            door_open=raw["door"] == "OPEN",
            command_on=raw["commanded"] == "RUNNING",
            measured_on=raw["measured"] == "RUNNING",
        )
        heating = sample.measured_on if independent else sample.command_on
        monitor.eval(DoorObservation(sample.door_open, heating))
        saw_heat |= heating
        pending = heating
    shutoff = "pending" if pending else ("fulfilled" if saw_heat else "not triggered")
    return monitor.errors_found(), shutoff


def main() -> None:
    """CLI entry point for replaying either a Java trace or a measurement fixture."""
    parser = argparse.ArgumentParser(description="Replay microwave traces with PyContract.")
    parser.add_argument("trace", type=Path, help="Path to a .jsonl trace or fixture file.")
    parser.add_argument(
        "--samples",
        action="store_true",
        help="Interpret the input as a command-vs.-measurement sample fixture.",
    )
    args = parser.parse_args()

    if args.samples:
        print(f"controller:  {replay_samples(args.trace, independent=False)}")
        print(f"measurement: {replay_samples(args.trace, independent=True)}")
    else:
        print(replay_java_trace(args.trace))


if __name__ == "__main__":
    main()
