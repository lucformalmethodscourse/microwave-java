"""Check the installed application's exit status and observations with redirected I/O."""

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
    [("--unknown",), ("--safe", "--partially-safe")],
    ids=["unknown", "conflicting"],
)
def test_invalid_flags(launcher: Path, flags: tuple[str, ...]) -> None:
    """Reject unknown or conflicting CLI flags before starting a session."""
    result = cli(launcher, "", *flags)
    assert result.returncode == 2
    assert result.stdout == ""
    assert "Usage: microwave-java" in result.stderr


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