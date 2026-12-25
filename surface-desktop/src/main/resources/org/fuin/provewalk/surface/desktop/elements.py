"""Answers every line on standard input with one line of JSON: what the app of a process shows.

    elements.py <process id>

A Flutter window describes itself to screen readers. Its view is embedded below a "filler", which must not be asked for its
place: it would ask its own process and wait for itself.
"""
import json
import sys

import gi

gi.require_version("Atspi", "2.0")
from gi.repository import Atspi  # noqa: E402

LIMIT_MILLIS = 5000
STATES = ("checked", "editable", "focused", "selected")


def belongs(process, wanted):
    """Whether it is the wanted process or was started by it."""
    while process > 1:
        if process == wanted:
            return True
        try:
            with open(f"/proc/{process}/stat", encoding="utf-8") as file:
                process = int(file.read().rsplit(")", 1)[1].split()[1])
        except OSError:
            return False
    return False


def add(node, embedded, found):
    role = node.get_role_name()
    if embedded:
        box = node.get_extents(Atspi.CoordType.WINDOW)
        states = node.get_state_set()
        found.append({
            "role": role,
            "label": node.get_name() or "",
            "value": Atspi.Text.get_text(node, 0, -1) if node.get_text_iface() else "",
            "bounds": [box.x, box.y, box.width, box.height],
            "states": [state.value_nick for state in states.get_states() if state.value_nick in STATES]})
    for i in range(node.get_child_count()):
        child = node.get_child_at_index(i)
        if child:
            add(child, embedded or role == "filler", found)


def elements(process):
    found, desktop = [], Atspi.get_desktop(0)
    for i in range(desktop.get_child_count()):
        app = desktop.get_child_at_index(i)
        if app and belongs(app.get_process_id(), process):
            add(app, False, found)
    return found


Atspi.init()
Atspi.set_timeout(LIMIT_MILLIS, LIMIT_MILLIS)
for _ in sys.stdin:
    try:
        answer = {"elements": elements(int(sys.argv[1]))}
    except gi.repository.GLib.GError as ex:
        # What is asked can disappear at the same moment.
        answer = {"error": str(ex)}
    print(json.dumps(answer), flush=True)
