#!/usr/bin/env python3
"""Speaks the explanations of a journey with ElevenLabs, one file per step.

    speak.py <explanations.yaml> <language> <voice id> <folder> < key

The key is read from standard input. Speech that was made before is kept: its name comes from the text and the voice.
"""
import hashlib
import json
import pathlib
import sys
import urllib.error
import urllib.request

import yaml

MODEL = "eleven_v4"


def speech_file(folder, text, language, voice):
    name = hashlib.sha256("\n".join((MODEL, voice, language, text)).encode()).hexdigest()[:16]
    return pathlib.Path(folder) / f"{name}.mp3"


def speak(text, language, voice, key):
    request = urllib.request.Request(
        f"https://api.elevenlabs.io/v1/text-to-speech/{voice}?output_format=mp3_44100_128",
        data=json.dumps({"text": text, "model_id": MODEL, "language_code": language}).encode(),
        headers={"xi-api-key": key, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            return response.read()
    except urllib.error.HTTPError as ex:
        sys.exit(f"ElevenLabs answered {ex.code}: {ex.read().decode(errors='replace')}")


def main():
    explanations, language, voice, folder = sys.argv[1:]
    key = sys.stdin.readline().strip()
    pathlib.Path(folder).mkdir(parents=True, exist_ok=True)
    for step in yaml.safe_load(open(explanations, encoding="utf-8"))["steps"]:
        if step.get("hidden"):
            continue
        text = step["speech"].strip()
        file = speech_file(folder, text, language, voice)
        if not file.exists():
            file.write_bytes(speak(text, language, voice, key))
            print(f"spoken: {step['bubble']}")


if __name__ == "__main__":
    main()
