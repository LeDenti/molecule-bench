#!/usr/bin/env python3
"""Détecte les groupes fonctionnels de chaque molécule à partir des atomes et des liaisons PubChem.

Règles simples et vérifiables (aucune bibliothèque de chimie) ; chaque groupe donne les indices
(base 0) des atomes à allumer. Usage : python3 -I outils/groupes.py  (réécrit app-data/molecules.json)
"""
import json
import pathlib

FICHIER = pathlib.Path(__file__).resolve().parent.parent / "app-data" / "molecules.json"


def voisins(m):
    v = {i: [] for i in range(len(m["atoms"]))}
    for a, b, o in m["bonds"]:
        v[a].append((b, o))
        v[b].append((a, o))
    return v


def el(m, i):
    return m["atoms"][i]["el"]


def cycles(m, v, tailles=(4, 5, 6)):
    """Cycles simples de 4, 5 ou 6 atomes lourds, sans doublon."""
    lourds = [i for i in v if el(m, i) != "H"]
    trouves = set()
    res = []

    def dfs(depart, courant, chemin):
        for n, _ in v[courant]:
            if el(m, n) == "H":
                continue
            if n == depart and len(chemin) in tailles:
                cle = frozenset(chemin)
                if cle not in trouves:
                    trouves.add(cle)
                    res.append(list(chemin))
            elif n not in chemin and len(chemin) < max(tailles) and n > depart:
                dfs(depart, n, chemin + [n])

    for d in lourds:
        dfs(d, d, [d])
    return res


def hydrogenes(m, v, i):
    return [n for n, _ in v[i] if el(m, n) == "H"]


def groupes(m):
    v = voisins(m)
    out = []
    pris_acide = set()
    # Acide carboxylique, ester, amide : un C avec un O doublement lié
    for c in range(len(m["atoms"])):
        if el(m, c) != "C":
            continue
        o_double = [n for n, o in v[c] if el(m, n) == "O" and o == 2]
        if not o_double:
            continue
        simples = [(n, o) for n, o in v[c] if o == 1 and el(m, n) in ("O", "N")]
        for n, _ in simples:
            if el(m, n) == "O" and hydrogenes(m, v, n):
                atomes = [c, o_double[0], n] + hydrogenes(m, v, n)
                out.append({"name": "Carboxylic acid", "atoms": atomes})
                pris_acide.update(atomes)
            elif el(m, n) == "O":
                out.append({"name": "Ester", "atoms": [c, o_double[0], n]})
                pris_acide.update([c, o_double[0], n])
            elif el(m, n) == "N":
                out.append({"name": "Amide", "atoms": [c, o_double[0], n] + hydrogenes(m, v, n)})
                pris_acide.update([c, o_double[0], n])
        if not simples and c not in pris_acide:
            out.append({"name": "Carbonyl (C=O)", "atoms": [c] + o_double})
            pris_acide.update([c] + o_double)
    # Hydroxyle : O-H hors acide
    for o in range(len(m["atoms"])):
        if el(m, o) == "O" and o not in pris_acide:
            hs = hydrogenes(m, v, o)
            lourds = [n for n, _ in v[o] if el(m, n) != "H"]
            if hs and lourds:
                out.append({"name": "Hydroxyl (OH)", "atoms": [o] + hs})
    # Amine : N avec au moins un H, hors amide ; un N-H pris dans un cycle n'est pas une amine
    dans_cycle = {a for cyc in cycles(m, v) for a in cyc}
    for n in range(len(m["atoms"])):
        if el(m, n) == "N" and n not in pris_acide:
            hs = hydrogenes(m, v, n)
            doubles = [x for x, o in v[n] if o == 2]
            if hs and not doubles:
                nom = "Ring N-H" if n in dans_cycle else "Amine (N-H)"
                out.append({"name": nom, "atoms": [n] + hs})
    # Cycles : aromatiques si toutes les liaisons du cycle alternent (Kekulé) ou portent des doubles
    for cyc in cycles(m, v):
        doubles = 0
        for i, a in enumerate(cyc):
            b = cyc[(i + 1) % len(cyc)]
            if any(n == b and o == 2 for n, o in v[a]):
                doubles += 1
        if len(cyc) == 6 and doubles == 3:
            nom = "Aromatic ring"
        elif len(cyc) == 5 and doubles == 2:
            nom = "Five-membered aromatic ring"
        elif len(cyc) == 4:
            nom = "4-membered ring (strained)"
        else:
            nom = f"{len(cyc)}-membered ring"
        out.append({"name": nom, "atoms": sorted(cyc)})
    # Dédoublonnage par ensemble d'atomes
    vus, final = set(), []
    for g in out:
        cle = (g["name"], frozenset(g["atoms"]))
        if cle not in vus:
            vus.add(cle)
            final.append({"name": g["name"], "atoms": sorted(set(g["atoms"]))})
    return final


def main():
    data = json.loads(FICHIER.read_text())
    for m in data["molecules"]:
        m["groups"] = groupes(m)
        resume = {}
        for g in m["groups"]:
            resume[g["name"]] = resume.get(g["name"], 0) + 1
        print(f"{m['id']:15} " + ", ".join(f"{k} ×{v}" for k, v in resume.items()))
    FICHIER.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")))


if __name__ == "__main__":
    main()
