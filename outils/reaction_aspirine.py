#!/usr/bin/env python3
"""Chemin de réaction réel : hydrolyse de l'aspirine (aspirine + eau -> acide salicylique + acide acétique).

Méthode : GFN2-xTB (bibliothèque tblite) avec solvant implicite eau (ALPB), optimisations et
chemin de réaction par NEB à image grimpante (ASE). Logiciels libres, calcul fait une fois sur le Mac ;
l'appli ne fait que rejouer les images.
  1. réactif = aspirine (PubChem 3D) + une molécule d'eau face au carbone de l'ester, optimisé ;
  2. produit = MÊMES atomes : l'oxygène de l'eau lié au carbone, la liaison ester C-O cassée,
     un hydrogène de l'eau passé sur l'oxygène du phénol, optimisé ;
  3. chemin NEB entre les deux ; énergie de chaque image.
Les numéros d'atomes ne changent jamais : l'appli anime chaque atome d'une image à l'autre.

Usage (environnement micromamba « chimie ») :
  ~/.micromamba/envs/chimie/bin/python -I outils/reaction_aspirine.py   (écrit app-data/reaction_aspirin.json)
"""
import json
import math
import pathlib
import sys

import numpy as np
from ase import Atoms
from ase.io import write
from ase.mep import NEB
from ase.optimize import BFGS, FIRE
from tblite.ase import TBLite

RACINE = pathlib.Path(__file__).resolve().parent.parent
TRAVAIL = RACINE / "calcul" / "aspirine"
EV_KCAL = 23.0605

# Indices (base 0) dans l'aspirine PubChem : O0 = oxygène de l'ester relié au cycle,
# O3 = C=O de l'acétyle, C11 = carbone du C=O de l'acétyle.
O_ESTER, O_CARBONYLE, C_CARBONYLE = 0, 3, 11


def calculateur():
    return TBLite(method="GFN2-xTB", solvation=("alpb", "water"), verbosity=0)


def lire_aspirine():
    data = json.loads((RACINE / "app-data" / "molecules.json").read_text())
    m = next(x for x in data["molecules"] if x["id"] == "aspirin")
    assert m["atoms"][O_ESTER]["el"] == "O" and m["atoms"][C_CARBONYLE]["el"] == "C"
    return [a["el"] for a in m["atoms"]], np.array([[a["x"], a["y"], a["z"]] for a in m["atoms"]])


def unit(v):
    return v / np.linalg.norm(v)


def ajouter_eau(symboles, pos):
    """L'eau à 3,0 Å du carbone du C=O, sur la face la plus dégagée, un H tourné vers l'oxygène de l'ester."""
    c, oe, oc = pos[C_CARBONYLE], pos[O_ESTER], pos[O_CARBONYLE]
    normale = unit(np.cross(oe - c, oc - c))
    autres = np.delete(pos, C_CARBONYLE, axis=0)
    o_eau = max((c + s * 3.0 * normale for s in (1, -1)), key=lambda o: np.min(np.linalg.norm(autres - o, axis=1)))
    v = unit(oe - o_eau)
    h1 = o_eau + 0.97 * v
    axe = unit(np.cross(v, c - o_eau))
    t = math.radians(104.5)
    rot = v * math.cos(t) + np.cross(axe, v) * math.sin(t) + axe * np.dot(axe, v) * (1 - math.cos(t))
    h2 = o_eau + 0.97 * unit(rot)
    return symboles + ["O", "H", "H"], np.vstack([pos, o_eau, h1, h2])


def optimiser(atomes, nom, fmax=0.03):
    atomes.calc = calculateur()
    BFGS(atomes, logfile=str(TRAVAIL / f"{nom}.log")).run(fmax=fmax, steps=800)
    write(TRAVAIL / f"{nom}.xyz", atomes)
    return atomes.get_potential_energy()


def liaisons(symboles, pos):
    """Liaisons déduites des distances (rayons covalents × 1,25) : elles cassent et se forment seules."""
    rayon = {"H": 0.31, "C": 0.76, "N": 0.71, "O": 0.66}
    res = []
    for i in range(len(symboles)):
        for j in range(i + 1, len(symboles)):
            if symboles[i] == "H" and symboles[j] == "H":
                continue
            if np.linalg.norm(pos[i] - pos[j]) < 1.25 * (rayon[symboles[i]] + rayon[symboles[j]]):
                res.append([i, j])
    return res


def fragment_acetyle(symboles, pos):
    """Atomes reliés au carbone du C=O sans passer par l'oxygène de l'ester (acétyle + méthyle et ses H)."""
    voisins = {i: set() for i in range(len(symboles))}
    for a, b in liaisons(symboles, pos):
        voisins[a].add(b)
        voisins[b].add(a)
    vus, pile = {C_CARBONYLE}, [C_CARBONYLE]
    while pile:
        for n in voisins[pile.pop()]:
            if n != O_ESTER and n not in vus:
                vus.add(n)
                pile.append(n)
    return sorted(vus)


def main():
    TRAVAIL.mkdir(parents=True, exist_ok=True)
    sym0, pos0 = lire_aspirine()
    n = len(sym0)
    O_EAU, H1, H2 = n, n + 1, n + 2
    symboles, pos = ajouter_eau(sym0, pos0)

    reactif = Atoms(symboles, positions=pos)
    e_r = optimiser(reactif, "reactif")
    print(f"réactif : E = {e_r:.3f} eV")

    # Produit : on écarte l'acétyle de l'oxygène de l'ester, on accroche l'O de l'eau au carbone,
    # et on pose H1 sur l'oxygène de l'ester ; puis optimisation libre.
    p = reactif.get_positions().copy()
    acetyle = fragment_acetyle(symboles, p)
    direction = unit(p[C_CARBONYLE] - p[O_ESTER])
    p[acetyle] += 1.2 * direction
    vers_c = unit(p[C_CARBONYLE] - p[O_EAU])
    decalage = p[C_CARBONYLE] - 1.36 * vers_c - p[O_EAU]
    p[[O_EAU, H2]] += decalage
    p[H1] = p[O_ESTER] + 0.97 * unit(p[H1] - p[O_ESTER] if np.linalg.norm(p[H1] - p[O_ESTER]) > 0.1 else -direction)
    produit = Atoms(symboles, positions=p)
    e_p = optimiser(produit, "produit")
    print(f"produit : E = {e_p:.3f} eV, bilan {(e_p - e_r) * EV_KCAL:+.1f} kcal/mol")

    lp = {tuple(b) for b in liaisons(symboles, produit.get_positions())}
    voulues = {tuple(sorted((O_EAU, C_CARBONYLE))), tuple(sorted((O_ESTER, H1)))}
    if not voulues <= lp or tuple(sorted((O_ESTER, C_CARBONYLE))) in lp:
        sys.exit(f"le produit n'est pas celui attendu : {sorted(lp)}")

    # 1) Chemin NEB global : 11 images intermédiaires, interpolation IDPP, puis image grimpante.
    #    (Avec 21 images, la bande dérive vers une autre réaction : l'acétyle passe sur l'acide.)
    images = [reactif.copy()] + [reactif.copy() for _ in range(11)] + [produit.copy()]
    for im in images:
        im.calc = calculateur()
    neb = NEB(images, climb=False, k=0.3, method="improvedtangent")
    neb.interpolate(method="idpp")
    FIRE(neb, logfile=str(TRAVAIL / "neb1.log")).run(fmax=0.2, steps=600)
    neb.climb = True
    converge = FIRE(neb, logfile=str(TRAVAIL / "neb2.log")).run(fmax=0.08, steps=800)
    print(f"NEB globale {'convergée' if converge else 'NON convergée'}")

    # 2) Affinage autour du sommet : nouvelle NEB entre l'image d'avant et celle d'après, 7 images dedans,
    #    puis on recolle ce segment à la place du sommet pour une courbe d'énergie bien résolue.
    e_glob = [im.get_potential_energy() for im in images]
    s = int(np.argmax(e_glob))
    a, b = max(s - 1, 0), min(s + 1, len(images) - 1)
    local = [images[a].copy()] + [images[a].copy() for _ in range(7)] + [images[b].copy()]
    for im in local:
        im.calc = calculateur()
    neb2 = NEB(local, climb=False, k=0.3, method="improvedtangent")
    neb2.interpolate(method="idpp")
    FIRE(neb2, logfile=str(TRAVAIL / "neb_local1.log")).run(fmax=0.2, steps=600)
    neb2.climb = True
    converge_local = FIRE(neb2, logfile=str(TRAVAIL / "neb_local2.log")).run(fmax=0.08, steps=800)
    print(f"NEB locale {'convergée' if converge_local else 'NON convergée'}")
    images = images[:a] + local + images[b + 1:]
    converge = converge and converge_local

    energies = [im.get_potential_energy() for im in images]
    rel = [(e - energies[0]) * EV_KCAL for e in energies]
    sommet = int(np.argmax(rel))
    print(f"barrière {rel[sommet]:.1f} kcal/mol (image {sommet}) ; bilan {rel[-1]:+.1f} kcal/mol")
    write(TRAVAIL / "chemin.xyz", images)

    sortie = {
        "id": "aspirin_hydrolysis",
        "name": "Aspirin + water → salicylic acid + acetic acid",
        "method": "GFN2-xTB (tblite) with implicit water (ALPB); climbing-image NEB (ASE), global band refined around the barrier",
        "converged": bool(converge),
        "note": "One water molecule and no catalyst, so this barrier is far above lab measurements near neutral pH "
                "(about 16 kcal/mol), where aspirin's own carboxylate and extra water molecules help move the proton.",
        "atoms": symboles,
        "frames": [np.round(im.get_positions(), 4).tolist() for im in images],
        "bonds": [liaisons(symboles, im.get_positions()) for im in images],
        "energy_kcal": [round(x, 2) for x in rel],
        "peak_index": sommet,
        "highlight": [O_ESTER, C_CARBONYLE, O_EAU, H1],
    }
    (RACINE / "app-data" / "reaction_aspirin.json").write_text(json.dumps(sortie, separators=(",", ":")))
    print("écrit app-data/reaction_aspirin.json")


if __name__ == "__main__":
    main()
