#!/usr/bin/env python3
"""Fabrique les deux sons de l'appli (créés de zéro, aucun droit d'auteur) :
pop.wav   : petit « pop » doux au toucher d'un atome ou d'un groupe ;
chime.wav : léger carillon à deux notes quand la réponse de Claude arrive.
Usage : python3 -I outils/sons.py
"""
import math
import pathlib
import struct
import wave

RAW = pathlib.Path(__file__).resolve().parent.parent / "MoleculeBench/app/src/main/res/raw"
SR = 44100


def ecrire(nom, echantillons):
    with wave.open(str(RAW / nom), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, s)) * 32000)) for s in echantillons))


def pop():
    n = int(0.09 * SR)
    out = []
    for i in range(n):
        t = i / SR
        f = 880 - 4000 * t  # glissando descendant court
        env = min(1, t / 0.004) * math.exp(-t / 0.025)
        out.append(0.55 * env * math.sin(2 * math.pi * f * t))
    return out


def chime():
    notes = [(0.0, 784.0), (0.11, 1175.0)]  # sol puis ré
    n = int(0.6 * SR)
    out = [0.0] * n
    for debut, f in notes:
        d = int(debut * SR)
        for i in range(n - d):
            t = i / SR
            env = min(1, t / 0.006) * math.exp(-t / 0.18)
            out[d + i] += 0.3 * env * (math.sin(2 * math.pi * f * t) + 0.3 * math.sin(4 * math.pi * f * t))
    return out


RAW.mkdir(parents=True, exist_ok=True)
ecrire("pop.wav", pop())
ecrire("chime.wav", chime())
print("pop.wav et chime.wav écrits")
