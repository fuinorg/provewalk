#!/usr/bin/env python3
"""Speaks the explanations of a journey with ElevenLabs, one file per explanation.

    speak.py <explanations.yaml> <language> <voice id> <folder> < key

A file pronunciation.<language>.yaml beside the explanations names words that the voice gets in another spelling.
The key is read from standard input. Speech that was made before is kept: its name comes from the text and the voice.
"""
import hashlib
import json
import pathlib
import re
import sys
import urllib.error
import urllib.request

import yaml

MODEL = "eleven_v4"


def speech_file(folder, text, language, voice):
    name = hashlib.sha256("\n".join((MODEL, voice, language, text)).encode()).hexdigest()[:16]
    return pathlib.Path(folder) / f"{name}.mp3"


def told(content):
    """Returns the explanations in their order, each with the number of its step and whether it comes before the step."""
    result = []
    for number, step in enumerate(content["steps"], 1):
        if step.get("hidden"):
            sys.exit("Hidden steps are not supported yet")
        if "before" in step:
            result.append((number, True, step["before"]["bubble"], step["before"]["speech"].strip()))
        result.append((number, False, step["bubble"], step["speech"].strip()))
    return result


def pronunciation(explanations, language):
    """Returns the words the voice gets in another spelling. A language without such a file has none."""
    file = pathlib.Path(explanations).parent / f"pronunciation.{language}.yaml"
    if not file.exists():
        return {}
    words = yaml.safe_load(file.read_text(encoding="utf-8"))
    if not isinstance(words, dict) or not all(isinstance(w, str) and w and isinstance(s, str) and s
                                              for w, s in words.items()):
        sys.exit(f"{file}: every line must be a word and its spelling for the voice")
    return words


def spoken(text, words):
    """Returns the text as the voice gets it. Only whole words are replaced; the subtitles keep the original."""
    if not words:
        return text
    pattern = r"(?<!\w)(" + "|".join(re.escape(w) for w in sorted(words, key=len, reverse=True)) + r")(?!\w)"
    return re.sub(pattern, lambda found: words[found[0]], text)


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
    words = pronunciation(explanations, language)
    pathlib.Path(folder).mkdir(parents=True, exist_ok=True)
    for _, _, bubble, text in told(yaml.safe_load(open(explanations, encoding="utf-8"))):
        text = spoken(text, words)
        file = speech_file(folder, text, language, voice)
        if not file.exists():
            file.write_bytes(speak(text, language, voice, key))
            print(f"spoken: {bubble}")


if __name__ == "__main__":
    main()
