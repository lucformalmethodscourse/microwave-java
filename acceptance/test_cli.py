"""Check the installed application's exit status and observations with redirected I/O."""

import json
import re
import subprocess
from pathlib import Path

import pytest


SCENARIOS = Path(__file__).resolve().parents[1] / "scenarios"
STATE_LINE = re.compile(r"^Door: +(OPEN|CLOSED) +Heat: +(OFF|RUNNING) +Time: +(\d+)$", re.M)


def cli(launcher: Path, commands: str, *flags: str) -> subprocess.CompletedProcess[str]:
    """Capture both output channels and bound the runtime of a scripted session."""
    return subprocess.run(
        [str(launcher), *flags], input=commands, capture_output=True, text=True, timeout=10
    )


def states(result: subprocess.CompletedProcess[str]) -> list[tuple[str, str, int]]:
    """Read displayed states on a clean exit, ignoring presentation-only padding."""
    assert result.returncode == 0, (result.stdout, result.stderr)
    assert result.stderr == ""
    return [(door, heat, int(time)) for door, heat, time in STATE_LINE.findall(result.stdout)]


@pytest.mark.parametrize("commands", ["", "q\na\n"], ids=["eof", "quit"])
def test_default_session(launcher: Path, commands: str) -> None:
    """Start unsafe in line mode and end without executing anything after quit."""
    result = cli(launcher, commands)
    assert states(result) == [("CLOSED", "OFF", 0)]
    assert "Safety: UNSAFE" in result.stdout
    assert "Timer: manual" in result.stdout
    assert "Enter one command per line:" in result.stdout


@pytest.mark.parametrize(
    "flags",
    [
        ("--unknown",),
        ("--safe", "--partially-safe"),
        ("--trace",),
        ("--trace", ""),
    ],
    ids=["unknown", "conflicting", "missing-trace-path", "empty-trace-path"],
)
def test_invalid_flags(launcher: Path, flags: tuple[str, ...]) -> None:
    """Reject unknown, conflicting, or incomplete CLI flags before starting a session."""
    result = cli(launcher, "", *flags)
    assert result.returncode == 2
    assert result.stdout == ""
    assert "Usage: microwave-java" in result.stderr


def test_trace_records_noops_rejections_and_normal_end(launcher: Path, tmp_path: Path) -> None:
    """Trace every attempted domain event including suppressed no-ops and rejections."""
    trace_path = tmp_path / "trace.jsonl"
    result = cli(launcher, "c\ns\na\ns\no\nh\nq\n", "--safe", "--trace", str(trace_path))
    assert result.returncode == 0, result.stderr
    assert result.stderr == ""

    records = [json.loads(line) for line in trace_path.read_text().splitlines()]
    assert records[0] == {
        "schemaVersion": 1,
        "type": "init",
        "mode": "SAFE",
        "autonomous": False,
        "initial": {"door": "CLOSED", "heat": "OFF", "remaining": 0},
    }
    assert [(r["step"], r["event"], r["outcome"], r["state"]) for r in records[1:-1]] == [
        (1, "CLOSE_DOOR", "ACCEPTED", {"door": "CLOSED", "heat": "OFF", "remaining": 0}),
        (2, "START", "NO_TIME", {"door": "CLOSED", "heat": "OFF", "remaining": 0}),
        (3, "ADD_TIME", "ACCEPTED", {"door": "CLOSED", "heat": "OFF", "remaining": 1}),
        (4, "START", "ACCEPTED", {"door": "CLOSED", "heat": "RUNNING", "remaining": 1}),
        (5, "OPEN_DOOR", "ACCEPTED", {"door": "OPEN", "heat": "OFF", "remaining": 1}),
    ]
    assert records[-1] == {"schemaVersion": 1, "type": "end", "status": "NORMAL", "steps": 5}


def test_contracts_across_variants_and_abnormal_trace(launcher: Path, tmp_path: Path) -> None:
    """Record a faulty committed step before failing fast with a contract diagnostic."""
    safe_result = cli(
        launcher,
        (SCENARIOS / "normal-countdown.txt").read_text(),
        "--safe",
        "--contracts",
    )
    assert safe_result.returncode == 0, safe_result.stderr
    assert "Contracts: enabled" in safe_result.stdout

    partial_start = cli(
        launcher,
        (SCENARIOS / "unsafe-start.txt").read_text(),
        "--partially-safe",
        "--contracts",
    )
    assert partial_start.returncode == 0, partial_start.stderr

    trace_path = tmp_path / "violation.jsonl"
    partial_opening = cli(
        launcher,
        (SCENARIOS / "unsafe-opening.txt").read_text(),
        "--partially-safe",
        "--contracts",
        "--trace",
        str(trace_path),
    )
    assert partial_opening.returncode == 3
    assert "Contract violation:" in partial_opening.stderr
    assert "MW1:doorSafe" in partial_opening.stderr

    records = [json.loads(line) for line in trace_path.read_text().splitlines()]
    assert [r["type"] for r in records] == ["init", "event", "event", "event", "end"]
    assert records[-2]["event"] == "OPEN_DOOR"
    assert records[-2]["state"] == {"door": "OPEN", "heat": "RUNNING", "remaining": 1}
    assert records[-1]["status"] == "ABNORMAL"
    assert records[-1]["steps"] == 3


def test_trace_failure_is_visible(launcher: Path, tmp_path: Path) -> None:
    """Fail visibly when the trace path cannot be opened for writing."""
    result = cli(launcher, "q\n", "--trace", str(tmp_path))
    assert result.returncode != 0
    assert "Trace error:" in result.stderr


def test_normal_countdown(launcher: Path) -> None:
    """Show every step of a deterministic manual countdown, including shutoff."""
    assert states(cli(launcher, (SCENARIOS / "normal-countdown.txt").read_text(), "--safe")) == [
        ("CLOSED", "OFF", 0),
        ("CLOSED", "OFF", 1),
        ("CLOSED", "OFF", 2),
        ("CLOSED", "RUNNING", 2),
        ("CLOSED", "RUNNING", 1),
        ("CLOSED", "OFF", 0),
    ]


def test_reset_and_unknown_command(launcher: Path) -> None:
    """Ignore an unknown input, accept uppercase commands, and stop on reset."""
    result = cli(launcher, "x\nA\nS\nR\n")
    assert states(result) == [
        ("CLOSED", "OFF", 0),
        ("CLOSED", "OFF", 1),
        ("CLOSED", "RUNNING", 1),
        ("CLOSED", "OFF", 0),
    ]
    assert "Unknown command." in result.stdout


@pytest.mark.parametrize(
    "flags,banner,guarded",
    [
        ((), "Safety: UNSAFE", False),
        (("--partially-safe",), "Safety: PARTIALLY SAFE", True),
        (("--safe",), "Safety: SAFE", True),
    ],
    ids=["unsafe", "partially-safe", "safe"],
)
def test_open_door_start(
    launcher: Path, flags: tuple[str, ...], banner: str, guarded: bool
) -> None:
    """Preserve the unsafe start defect and verify both repaired variants reject it."""
    result = cli(launcher, (SCENARIOS / "unsafe-start.txt").read_text(), *flags)
    before_start = [("CLOSED", "OFF", 0), ("OPEN", "OFF", 0), ("OPEN", "OFF", 1)]
    assert banner in result.stdout
    if guarded:
        assert states(result) == before_start
        assert "Rejected: door is open." in result.stdout
    else:
        assert states(result) == [*before_start, ("OPEN", "RUNNING", 1)]


@pytest.mark.parametrize(
    "flags,heat",
    [((), "RUNNING"), (("--partially-safe",), "RUNNING"), (("--safe",), "OFF")],
    ids=["unsafe", "partially-safe", "safe"],
)
def test_opening_while_heating(launcher: Path, flags: tuple[str, ...], heat: str) -> None:
    """Expose why guarding start alone leaves opening while heating broken."""
    result = cli(launcher, (SCENARIOS / "unsafe-opening.txt").read_text(), *flags)
    assert states(result) == [
        ("CLOSED", "OFF", 0),
        ("CLOSED", "OFF", 1),
        ("CLOSED", "RUNNING", 1),
        ("OPEN", heat, 1),
    ]


def test_pause_resume(launcher: Path) -> None:
    """Closing after a safe opening keeps the time and requires an explicit restart."""
    result = cli(launcher, (SCENARIOS / "pause-resume.txt").read_text(), "--safe")
    assert states(result) == [
        ("CLOSED", "OFF", 0),
        ("CLOSED", "OFF", 1),
        ("CLOSED", "OFF", 2),
        ("CLOSED", "RUNNING", 2),
        ("OPEN", "OFF", 2),
        ("CLOSED", "OFF", 2),
        ("CLOSED", "RUNNING", 2),
        ("CLOSED", "RUNNING", 1),
        ("CLOSED", "OFF", 0),
    ]


def test_reset_running(launcher: Path) -> None:
    """Resetting while running stops heating and clears time."""
    result = cli(launcher, (SCENARIOS / "reset-running.txt").read_text(), "--safe")
    assert states(result) == [
        ("CLOSED", "OFF", 0),
        ("CLOSED", "OFF", 1),
        ("CLOSED", "OFF", 2),
        ("CLOSED", "RUNNING", 2),
        ("CLOSED", "OFF", 0),
    ]


def test_rejected_start(launcher: Path) -> None:
    """Starting with zero time is rejected without changing state."""
    result = cli(launcher, (SCENARIOS / "rejected-start.txt").read_text(), "--safe")
    assert states(result) == [("CLOSED", "OFF", 0)]
    assert "Rejected: no time remaining." in result.stdout


@pytest.mark.parametrize(
    "scenario",
    ["nonprogress.txt", "nonprogress-stuttering.txt"],
    ids=["nonprogress", "stuttering"],
)
def test_nonprogress_scenarios(launcher: Path, scenario: str) -> None:
    """Manual heating persists without ticks, and no-op closes suppress duplicate prints."""
    result = cli(launcher, (SCENARIOS / scenario).read_text(), "--safe")
    assert states(result) == [
        ("CLOSED", "OFF", 0),
        ("CLOSED", "OFF", 1),
        ("CLOSED", "RUNNING", 1),
    ]


def test_time_limit(launcher: Path) -> None:
    """Reject the hundredth add-time request without displaying a new state."""
    result = cli(launcher, (SCENARIOS / "time-limit.txt").read_text())
    assert states(result) == [("CLOSED", "OFF", time) for time in range(100)]
    assert "Rejected: time is already at the limit." in result.stdout


@pytest.mark.parametrize(
    "flags",
    [("--auto",), ("--partially-safe", "--auto"), ("--safe", "--auto")],
    ids=["unsafe", "partially-safe", "safe"],
)
def test_auto_disables_manual_tick(launcher: Path, flags: tuple[str, ...]) -> None:
    """Autonomous mode works with every safety variant and disables manual ticks."""
    result = cli(launcher, "t\n", *flags)
    assert states(result) == [("CLOSED", "OFF", 0)]
    assert "Timer: autonomous" in result.stdout
    assert "Manual ticks are unavailable in autonomous mode." in result.stdout