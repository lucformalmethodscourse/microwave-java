"""Locate the installed launcher; the Python suite never builds Java itself."""

import os
from pathlib import Path

import pytest


@pytest.fixture(scope="session")
def launcher() -> Path:
    """Require an installed distribution instead of skipping a missing build."""
    name = "microwave-java.bat" if os.name == "nt" else "microwave-java"
    path = Path(__file__).resolve().parents[1] / "build/install/microwave-java/bin" / name
    if not path.is_file():
        pytest.fail(f"Missing launcher: {path}. Run Gradle's installDist task first.", pytrace=False)
    return path