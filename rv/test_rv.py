"""End-to-end offline PyContract replay tests over Java traces and measurement fixtures."""

import os
from pathlib import Path
import subprocess

import pytest

from replay import TraceVerdict, replay_java_trace, replay_samples

ROOT = Path(__file__).resolve().parents[1]
SCENARIOS = ROOT / "scenarios"
FIXTURES = Path(__file__).resolve().parent / "fixtures"


@pytest.fixture(scope="session")
def launcher() -> Path:
    """Require an installed Java launcher to generate fresh traces."""
    name = "microwave-java.bat" if os.name == "nt" else "microwave-java"
    path = ROOT / "build/install/microwave-java/bin" / name
    if not path.is_file():
        pytest.fail(f"Missing launcher: {path}. Run Gradle's installDist task first.", pytrace=False)
    return path


def record_trace(
    launcher: Path, tmp_path: Path, scenario: str, *flags: str
) -> tuple[subprocess.CompletedProcess[str], Path]:
    """Run a shared scenario with --trace enabled and return the result and trace path."""
    trace_path = tmp_path / f"{scenario}.jsonl"
    result = subprocess.run(
        [str(launcher), *flags, "--trace", str(trace_path)],
        input=(SCENARIOS / scenario).read_text(encoding="utf-8"),
        capture_output=True,
        text=True,
        timeout=10,
    )
    return result, trace_path


def test_normal_countdown_trace(launcher: Path, tmp_path: Path) -> None:
    """Normal countdown satisfies all monitors and fulfills the shutoff obligation."""
    result, trace = record_trace(launcher, tmp_path, "normal-countdown.txt", "--safe")
    assert result.returncode == 0, result.stderr
    assert replay_java_trace(trace) == TraceVerdict(
        steps=5,
        complete=True,
        end_status="NORMAL",
        door_violation=False,
        transition_violation=False,
        shutoff_status="fulfilled",
    )


@pytest.mark.parametrize(
    "flags,expected_violation",
    [((), True), (("--partially-safe",), False), (("--safe",), False)],
    ids=["unsafe", "partially-safe", "safe"],
)
def test_unsafe_start_trace(
    launcher: Path, tmp_path: Path, flags: tuple[str, ...], expected_violation: bool
) -> None:
    """PyContract detects the open-door start violation only in UNSAFE mode."""
    result, trace = record_trace(launcher, tmp_path, "unsafe-start.txt", *flags)
    assert result.returncode == 0, result.stderr
    verdict = replay_java_trace(trace)
    assert verdict.door_violation is expected_violation
    assert verdict.complete is True
    assert verdict.end_status == "NORMAL"


@pytest.mark.parametrize(
    "flags,expected_violation",
    [((), True), (("--partially-safe",), True), (("--safe",), False)],
    ids=["unsafe", "partially-safe", "safe"],
)
def test_unsafe_opening_trace(
    launcher: Path, tmp_path: Path, flags: tuple[str, ...], expected_violation: bool
) -> None:
    """PyContract detects opening-while-heating in UNSAFE and PARTIALLY_SAFE, not SAFE."""
    result, trace = record_trace(launcher, tmp_path, "unsafe-opening.txt", *flags)
    assert result.returncode == 0, result.stderr
    verdict = replay_java_trace(trace)
    assert verdict.door_violation is expected_violation
    assert verdict.transition_violation is expected_violation


@pytest.mark.parametrize(
    "scenario,expected_steps",
    [("nonprogress.txt", 2), ("nonprogress-stuttering.txt", 5)],
    ids=["nonprogress", "stuttering"],
)
def test_nonprogress_leaves_pending_obligation(
    launcher: Path, tmp_path: Path, scenario: str, expected_steps: int
) -> None:
    """Finite nonprogress prefixes leave shutoff pending without false safety errors."""
    result, trace = record_trace(launcher, tmp_path, scenario, "--safe")
    assert result.returncode == 0, result.stderr
    assert replay_java_trace(trace) == TraceVerdict(
        steps=expected_steps,
        complete=True,
        end_status="NORMAL",
        door_violation=False,
        transition_violation=False,
        shutoff_status="pending",
    )


@pytest.mark.parametrize("scenario", ["rejected-start.txt", "time-limit.txt"])
def test_rejections_preserve_state(launcher: Path, tmp_path: Path, scenario: str) -> None:
    """MW9 rejection preservation holds across rejected starts and boundary limits."""
    result, trace = record_trace(launcher, tmp_path, scenario, "--safe")
    assert result.returncode == 0, result.stderr
    verdict = replay_java_trace(trace)
    assert verdict.door_violation is False
    assert verdict.transition_violation is False
    assert verdict.shutoff_status == "not triggered"


def test_faulty_trace_survives_online_contract_abort(launcher: Path, tmp_path: Path) -> None:
    """Online --contracts abort leaves an ABNORMAL end record after the faulty step."""
    result, trace = record_trace(
        launcher, tmp_path, "unsafe-opening.txt", "--partially-safe", "--contracts"
    )
    assert result.returncode == 3
    verdict = replay_java_trace(trace)
    assert verdict.complete is True
    assert verdict.end_status == "ABNORMAL"
    assert verdict.door_violation is True
    assert verdict.transition_violation is True


def test_truncated_trace_is_marked_incomplete(launcher: Path, tmp_path: Path) -> None:
    """A trace missing its final end record is reported as incomplete."""
    _, trace = record_trace(launcher, tmp_path, "normal-countdown.txt", "--safe")
    lines = trace.read_text(encoding="utf-8").splitlines()
    truncated = tmp_path / "truncated.jsonl"
    truncated.write_text("\n".join(lines[:-1]) + "\n", encoding="utf-8")

    verdict = replay_java_trace(truncated)
    assert verdict.complete is False
    assert verdict.end_status is None
    assert verdict.steps == 5


def test_command_vs_measurement_disagreement() -> None:
    """Controller-only observation misses a physical heating fault that sensors catch."""
    fixture = FIXTURES / "command-measurement-disagreement.jsonl"
    assert replay_samples(fixture, independent=False) == (False, "fulfilled")
    assert replay_samples(fixture, independent=True) == (True, "pending")
