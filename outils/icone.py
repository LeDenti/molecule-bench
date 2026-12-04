#!/usr/bin/env python3
"""Dessine l'icône de Molecule Bench : une molécule en boules et bâtonnets, un atome rose (signature de l'appli).

Écrit le premier plan de l'icône 3D PICO (icon_3d_layer_1 + sa silhouette icon_3d_sdf_1), l'icône plate
(ic_spatial_launcher = fond du modèle + premier plan) et le premier plan de l'icône adaptative Android.
Le fond (icon_3d_layer_0 / sdf_0) du modèle PICO est gardé tel quel.
Usage : ~/.micromamba/envs/chimie/bin/python -I outils/icone.py
"""
import math
import pathlib

from PIL import Image, ImageChops, ImageDraw, ImageFilter

RES = pathlib.Path(__file__).resolve().parent.parent / "MoleculeBench/app/src/main/res"
N = 1024
SS = 3  # sur-échantillonnage pour des bords lisses

# Atomes : (x, y, rayon, couleur claire, couleur sombre), coordonnées sur une grille de 1024.
ATOMES = [
    (512, 470, 120, (110, 116, 128), (32, 35, 42)),     # carbone central
    (330, 360, 88, (255, 120, 110), (150, 20, 18)),      # oxygène
    (700, 360, 88, (120, 150, 255), (25, 45, 160)),      # azote
    (420, 670, 70, (255, 255, 255), (165, 170, 180)),    # hydrogène
    (640, 680, 92, (255, 120, 205), (190, 20, 120)),     # atome allumé en rose
]
LIAISONS = [(0, 1), (0, 2), (0, 3), (0, 4)]


def boule(draw, cx, cy, r, clair, sombre, s):
    """Sphère ombrée : dégradé radial décalé vers le haut à gauche (lumière)."""
    lx, ly = cx - 0.35 * r, cy - 0.40 * r
    for k in range(int(r * s), 0, -1):
        t = k / (r * s)
        # le centre du dégradé glisse de la lumière vers le centre de la boule
        px = (cx + (lx - cx) * (1 - t)) * s
        py = (cy + (ly - cy) * (1 - t)) * s
        mix = t ** 1.4
        col = tuple(int(clair[i] * (1 - mix) + sombre[i] * mix) for i in range(3)) + (255,)
        draw.ellipse([px - k, py - k, px + k, py + k], fill=col)


def premier_plan():
    big = Image.new("RGBA", (N * SS, N * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(big)
    for a, b in LIAISONS:
        x1, y1 = ATOMES[a][:2]
        x2, y2 = ATOMES[b][:2]
        d.line([(x1 * SS, y1 * SS), (x2 * SS, y2 * SS)], fill=(205, 210, 220, 255), width=44 * SS)
    for x, y, r, clair, sombre in sorted(ATOMES, key=lambda a: a[2]):
        boule(d, x, y, r, clair, sombre, SS)
    # contour fin pour que le motif ressorte sur le fond clair
    return big.resize((N, N), Image.LANCZOS)


def silhouette(img):
    """Silhouette type SDF : blanc à l'intérieur, bord adouci sur ~14 px (comme le modèle PICO)."""
    a = img.getchannel("A").point(lambda v: 255 if v > 8 else 0)
    flou = a.filter(ImageFilter.GaussianBlur(7))
    bord = ImageChops.subtract(flou, a).point(lambda v: min(255, v * 2))
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    blanc = Image.new("RGBA", img.size, (255, 255, 255, 255))
    gris = Image.new("RGBA", img.size, (128, 128, 128, 255))
    out.paste(gris, mask=bord)
    out.paste(blanc, mask=a)
    return out


def main():
    fg = premier_plan()
    fg.save(RES / "drawable/icon_3d_layer_1.png")
    silhouette(fg).save(RES / "drawable/icon_3d_sdf_1.png")
    fond = Image.open(RES / "drawable/icon_3d_layer_0.png").convert("RGBA")
    plat = fond.copy()
    plat.alpha_composite(fg)
    plat.save(RES / "mipmap-xxxhdpi/ic_spatial_launcher.png")
    # icône adaptative Android : 1424 px, motif dans la zone sûre (≈ 66 %)
    ad = Image.new("RGBA", (1424, 1424), (0, 0, 0, 0))
    petit = fg.resize((940, 940), Image.LANCZOS)
    ad.alpha_composite(petit, ((1424 - 940) // 2, (1424 - 940) // 2))
    ad.save(RES / "drawable/ic_launcher_foreground.png")
    print("icônes écrites")


if __name__ == "__main__":
    main()
