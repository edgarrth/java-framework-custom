"""Lectura estricta compartida de reportes, HAR y cuerpos usados como evidencia."""
import json


def unique_members(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("Duplicate JSON member in evidence")
        result[key] = value
    return result


def loads_json(text):
    return json.loads(text, object_pairs_hook=unique_members)


def load_json(path):
    return loads_json(path.read_text(encoding="utf-8"))
