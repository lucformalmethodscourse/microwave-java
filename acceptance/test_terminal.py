"""Exercise JLine against a Unix pseudo-terminal with bounded waits and cleanup."""

import errno
import os
import re
import select
import signal
import subprocess
import sys
from collections.abc import Iterator
from contextlib import contextmanager
from pathlib import Path
from time import monotonic

import pytest


if sys.platform not in {"darwin", "linux"}:
    pytest.skip("pseudo-terminal smoke tests support macOS and Linux", allow_module_level=True)

import pty
import termios


TIMEOUT = 10
INITIAL = rb"Door: +CLOSED +Heat: +OFF +Time: +00\r?\n"
ADDED = rb"Door: +CLOSED +Heat: +OFF +Time: +01\r?\n"
RUNNING = rb"Door: +CLOSED +Heat: +RUNNING +Time: +01\r?\n"


class TerminalSession:
    """Drive an isolated child terminal, consuming observed output in order."""

    def __init__(self, process: subprocess.Popen[bytes], master: int) -> None:
        """Use the master side for input and combined user-visible output."""
        self.process: subprocess.Popen[bytes] = process
        self.master: int = master
        self.pending: bytes = b""
        self.transcript: bytes = b""

    def send(self, keys: bytes) -> None:
        """Send literal terminal bytes without adding a newline."""
        os.write(self.master, keys)

    def expect(self, pattern: bytes) -> bytes:
        """Consume through the next matching output or fail with the transcript."""
        deadline = monotonic() + TIMEOUT
        while True:
            if (match := re.search(pattern, self.pending)) is not None:
                consumed = self.pending[: match.end()]
                self.pending = self.pending[match.end() :]
                return consumed
            remaining = deadline - monotonic()
            if remaining <= 0 or not select.select([self.master], [], [], remaining)[0]:
                break
            try:
                chunk = os.read(self.master, 4096)
            except OSError as error:
                if error.errno != errno.EIO:
                    raise
                break  # Linux can signal PTY EOF as EIO.
            if not chunk:
                break
            self.pending += chunk
            self.transcript += chunk
        pytest.fail(f"Expected {pattern!r}; terminal output: {self.transcript!r}")


@contextmanager
def terminal(launcher: Path, *flags: str) -> Iterator[TerminalSession]:
    """Require immediate-key mode and check tty restoration after a normal test body."""
    master, slave = pty.openpty()
    try:
        # Start with echo and canonical input enabled even on a headless runner.
        settings = termios.tcgetattr(master)
        settings[3] |= termios.ECHO | termios.ICANON
        termios.tcsetattr(master, termios.TCSANOW, settings)
        initial = terminal_settings(master)
        process = subprocess.Popen(
            [str(launcher), *flags],
            stdin=slave,
            stdout=slave,
            stderr=slave,
            env={**os.environ, "TERM": "xterm"},
        )
        try:
            session = TerminalSession(process, master)
            session.expect(rb"Press a command key \(no Enter\):")
            session.expect(INITIAL)
            assert termios.tcgetattr(master)[3] & (termios.ICANON | termios.ECHO) == 0
            yield session
            # macOS can revoke the slave descriptor on child exit; the master still owns the PTY.
            assert terminal_settings(master) == initial, "JLine did not restore terminal settings"
        finally:
            if process.poll() is None:
                process.kill()
                process.wait(timeout=TIMEOUT)
    finally:
        os.close(slave)
        os.close(master)


def terminal_settings(fd: int) -> list[int | list[int | bytes]]:
    """Compare terminal settings without the kernel's transient pending-input flag."""
    settings = termios.tcgetattr(fd)
    settings[3] &= ~getattr(termios, "PENDIN", 0)
    return settings


def test_immediate_key_and_ignored_special_keys(launcher: Path) -> None:
    """Ignore arrow and function keys, including a sequence ending in command letter R."""
    with terminal(launcher) as session:
        session.send(b"A")
        session.expect(ADDED)
        # A leaked uppercase R from F3 would reset the countdown to zero.
        session.send(b"\x1b[A\x1bORh")
        observed = session.expect(rb"Press a command key \(no Enter\):")
        assert b"Door:" not in observed
        assert b"Unknown command" not in observed
        session.send(b"q")
        assert session.process.wait(timeout=TIMEOUT) == 0


def test_autonomous_countdown_while_waiting_for_input(launcher: Path) -> None:
    """Observe heater shutoff without entering a tick or using a fixed sleep."""
    with terminal(launcher, "--safe", "--auto") as session:
        session.send(b"a")
        session.expect(ADDED)
        session.send(b"s")
        session.expect(RUNNING)
        session.expect(INITIAL)
        session.send(b"q")
        assert session.process.wait(timeout=TIMEOUT) == 0


@pytest.mark.parametrize("key", [b"\x03", b"\x04"], ids=["ctrl-c", "ctrl-d"])
def test_control_key_exit_restores_terminal(launcher: Path, key: bytes) -> None:
    """Treat raw-mode Ctrl-C and Ctrl-D as normal input termination."""
    with terminal(launcher) as session:
        session.send(key)
        assert session.process.wait(timeout=TIMEOUT) == 0


def test_sigint_restores_terminal(launcher: Path) -> None:
    """A process signal must not deadlock JLine shutdown while input is idle."""
    with terminal(launcher) as session:
        session.process.send_signal(signal.SIGINT)
        assert session.process.wait(timeout=TIMEOUT) in {130, -signal.SIGINT}