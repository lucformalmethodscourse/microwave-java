"""PyContract monitors for offline microwave traces and independent sensor readings."""

from dataclasses import dataclass

from pycontract import AlwaysState, ErrorState, Monitor, error, initial


@dataclass(frozen=True)
class StateSnapshot:
    """Immutable microwave state observed at a coherent sample boundary."""

    door: str
    heat: str
    remaining: int


@dataclass(frozen=True)
class Sample:
    """One coherent observation, separating commanded heat from physical measurement."""

    door_open: bool
    command_on: bool
    measured_on: bool


@dataclass(frozen=True)
class DoorObservation:
    """Single-signal snapshot fed to DoorSafetyMonitor."""

    door_open: bool
    heating: bool


@dataclass(frozen=True)
class TransitionEvent:
    """One atomic transition step from a schemaVersion 1 Java trace."""

    step: int
    event: str
    outcome: str
    before: StateSnapshot
    after: StateSnapshot


class DoorSafetyMonitor(Monitor):
    """Check MW1 (door safety) at every observed snapshot."""

    @initial
    class Inspect(AlwaysState):
        """Keep inspecting after valid and invalid samples alike."""

        def transition(self, event: DoorObservation) -> ErrorState | None:
            """Report an open door while heating is active."""
            if event.door_open and event.heating:
                return error("MW1 violated: door open with heating on")
            return None


class TransitionMonitor(Monitor):
    """Check MW1–MW11 across consecutive schemaVersion 1 controller transitions."""

    @initial
    class Inspect(AlwaysState):
        """Check invariants and operation postconditions for every recorded step."""

        def transition(self, event: TransitionEvent) -> ErrorState | None:
            """Return an error state if the recorded transition violates MW1–MW11."""
            before = event.before
            after = event.after
            if after.door == "OPEN" and after.heat == "RUNNING":
                return error(f"step {event.step}: MW1 violated ({event.event} -> {after})")
            if after.heat == "RUNNING" and after.remaining <= 0:
                return error(f"step {event.step}: MW2 violated ({after})")
            if after.remaining < 0 or after.remaining > 99:
                return error(f"step {event.step}: MW3 violated ({after})")
            if event.outcome != "ACCEPTED" and after != before:
                return error(f"step {event.step}: MW9 violated (rejection changed state)")
            if event.event == "OPEN_DOOR" and (
                after.door != "OPEN" or after.heat != "OFF" or after.remaining != before.remaining
            ):
                return error(f"step {event.step}: MW4 violated ({before} -> {after})")
            if event.event == "CLOSE_DOOR" and (
                after.door != "CLOSED"
                or after.heat != before.heat
                or after.remaining != before.remaining
            ):
                return error(f"step {event.step}: MW5 violated ({before} -> {after})")
            if event.event == "RESET" and (
                after.heat != "OFF" or after.remaining != 0 or after.door != before.door
            ):
                return error(f"step {event.step}: MW6 violated ({before} -> {after})")
            if (
                event.event == "TICK"
                and event.outcome == "ACCEPTED"
                and after.remaining != before.remaining - 1
            ):
                return error(f"step {event.step}: MW7 violated ({before} -> {after})")
            if (
                event.event == "TICK"
                and event.outcome == "ACCEPTED"
                and before.remaining == 1
                and after.heat != "OFF"
            ):
                return error(f"step {event.step}: MW8 violated ({before} -> {after})")
            if (
                event.event == "START"
                and before.door == "CLOSED"
                and before.heat == "OFF"
                and before.remaining > 0
                and (event.outcome != "ACCEPTED" or after.heat != "RUNNING")
            ):
                return error(f"step {event.step}: MW10 violated ({before} -> {after})")
            if (
                event.event == "ADD_TIME"
                and before.heat == "OFF"
                and before.remaining < 99
                and (event.outcome != "ACCEPTED" or after.remaining != before.remaining + 1)
            ):
                return error(f"step {event.step}: MW11 violated ({before} -> {after})")
            return None
