#!/usr/bin/env python3
"""Télécharge les conformères 3D de PubChem et les convertit en JSON compact pour l'appli.

Source des données : PubChem (NCBI/NLM), domaine public.
Usage : python3 -I outils/pubchem_vers_json.py  (écrit app-data/molecules.json)
"""
import json
import pathlib
import sys
import time
import urllib.parse
import urllib.request

MOLECULES = [
    # (identifiant, nom anglais affiché, nom de recherche PubChem)
    ("water", "Water", "water"),
    ("carbon_dioxide", "Carbon dioxide", "carbon dioxide"),
    ("ozone", "Ozone", "ozone"),
    ("ethanol", "Ethanol", "ethanol"),
    ("urea", "Urea", "urea"),
    ("caffeine", "Caffeine", "caffeine"),
    ("aspirin", "Aspirin", "aspirin"),
    ("paracetamol", "Paracetamol", "acetaminophen"),
    ("ibuprofen", "Ibuprofen", "ibuprofen"),
    ("vanillin", "Vanillin", "vanillin"),
    ("menthol", "Menthol", "menthol"),
    ("capsaicin", "Capsaicin", "capsaicin"),
    ("limonene", "Limonene", "limonene"),
    ("glucose", "Glucose", "beta-D-glucose"),
    ("sucrose", "Sucrose", "sucrose"),
    ("citric_acid", "Citric acid", "citric acid"),
    ("ascorbic_acid", "Vitamin C", "ascorbic acid"),
    ("dopamine", "Dopamine", "dopamine"),
    ("adrenaline", "Adrenaline", "epinephrine"),
    ("serotonin", "Serotonin", "serotonin"),
    ("melatonin", "Melatonin", "melatonin"),
    ("nicotine", "Nicotine", "nicotine"),
    ("cholesterol", "Cholesterol", "cholesterol"),
    ("penicillin_g", "Penicillin G", "penicillin G"),
]

SYMBOLES = {1: "H", 6: "C", 7: "N", 8: "O", 9: "F", 15: "P", 16: "S", 17: "Cl", 35: "Br", 53: "I"}
BASE = "https://pubchem.ncbi.nlm.nih.gov/rest/pug/compound/name/{}/JSON?record_type=3d"


def lire(url: str) -> dict:
    requete = urllib.request.Request(url, headers={"User-Agent": "molecule-bench-data-script"})
    with urllib.request.urlopen(requete, timeout=30) as reponse:
        return json.load(reponse)


def convertir(ident: str, nom: str, recherche: str) -> dict:
    donnees = lire(BASE.format(urllib.parse.quote(recherche)))
    compose = donnees["PC_Compounds"][0]
    cid = compose["id"]["id"]["cid"]
    elements = compose["atoms"]["element"]
    conf = compose["coords"][0]["conformers"][0]
    xs, ys, zs = conf["x"], conf["y"], conf["z"]
    atomes = []
    for i, numero in enumerate(elements):
        if numero not in SYMBOLES:
            raise ValueError(f"{ident} : élément {numero} non prévu")
        atomes.append({"el": SYMBOLES[numero], "x": round(xs[i], 4), "y": round(ys[i], 4), "z": round(zs[i], 4)})
    b = compose.get("bonds", {})
    liaisons = [[a - 1, c - 1, o] for a, c, o in zip(b.get("aid1", []), b.get("aid2", []), b.get("order", []))]
    # Contrôles simples : indices valides, aucun atome isolé hors molécules monoatomiques
    n = len(atomes)
    assert all(0 <= a < n and 0 <= c < n for a, c, _ in liaisons), ident
    lies = {a for a, _, _ in liaisons} | {c for _, c, _ in liaisons}
    assert n == 1 or len(lies) == n, f"{ident} : atome sans liaison"
    return {"id": ident, "name": nom, "cid": cid, "atoms": atomes, "bonds": liaisons}


def main() -> int:
    sortie = pathlib.Path(__file__).resolve().parent.parent / "app-data" / "molecules.json"
    sortie.parent.mkdir(parents=True, exist_ok=True)
    resultat = []
    for ident, nom, recherche in MOLECULES:
        try:
            m = convertir(ident, nom, recherche)
        except Exception as erreur:  # on signale et on continue
            print(f"ÉCHEC {ident} : {erreur}", file=sys.stderr)
            continue
        print(f"{ident:15} CID {m['cid']:>8}  {len(m['atoms']):3} atomes  {len(m['bonds']):3} liaisons")
        resultat.append(m)
        time.sleep(0.3)  # PubChem demande au plus 5 requêtes par seconde
    sortie.write_text(json.dumps({"source": "PubChem (NCBI/NLM), public domain", "molecules": resultat},
                                 ensure_ascii=False, separators=(",", ":")))
    print(f"{len(resultat)}/{len(MOLECULES)} molécules écrites dans {sortie}")
    return 0 if len(resultat) == len(MOLECULES) else 1


if __name__ == "__main__":
    sys.exit(main())
