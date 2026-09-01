# -*- coding: utf-8 -*-
"""Disegna l'icona del portafoglio (bianco su nero) a piena risoluzione,
supersamplata per bordi puliti, e la esporta in tutte le taglie che servono
ad Android (icone legacy quadrate, rotonde, e il livello adattivo) e a
Desktop/Windows (PNG e ICO multi-risoluzione).
"""
import os
from PIL import Image, ImageDraw

S = 4  # fattore di supersampling
N = 1000 * S

WHITE = (255, 255, 255, 255)
BLACK_OPAQUE = (0, 0, 0, 255)
TRANSPARENT = (0, 0, 0, 0)

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def rr(draw, box, radius, fill):
    draw.rounded_rectangle(box, radius=radius, fill=fill)


def disegna_portafoglio(scala=1.0):
    """Il glifo del portafoglio, bianco su sfondo trasparente.

    [scala] restringe il disegno attorno al centro del canvas: serve per il
    livello adattivo di Android, che deve stare dentro la "zona sicura"
    (circa il 66% del canvas) o rischia di essere tagliato dalle maschere
    diverse che i vari launcher applicano.
    """
    img = Image.new("RGBA", (N, N), TRANSPARENT)
    d = ImageDraw.Draw(img)
    c = N / 2

    def p(v):
        # v e' in millesimi del canvas (0-1000); una posizione si scala
        # attorno al centro, cosi' il disegno resta centrato mentre si
        # restringe.
        return c + (v * S - c) * scala

    def r(v):
        # un raggio o uno spessore e' una distanza, non una posizione: si
        # scala e basta, senza lo spostamento verso il centro.
        return v * S * scala

    corpo = (p(160), p(350), p(840), p(750))
    rr(d, corpo, r(90), WHITE)

    lembo = (p(580), p(220), p(845), p(440))
    rr(d, lembo, r(70), WHITE)

    d.ellipse((p(675), p(295), p(770), p(390)), fill=(0, 0, 0, 255))

    rr(d, (p(240), p(450), p(760), p(494)), r(22), (0, 0, 0, 255))

    return img


def su_nero(fg):
    """Compone il glifo trasparente su uno sfondo nero pieno, edge-to-edge."""
    out = Image.new("RGBA", fg.size, BLACK_OPAQUE)
    out.paste(fg, (0, 0), fg)
    return out


def ritaglio_rotondo(img):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).ellipse((0, 0, img.size[0], img.size[1]), fill=255)
    out = Image.new("RGBA", img.size, TRANSPARENT)
    out.paste(img, (0, 0), mask)
    return out


def salva(img, path, size):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.resize((size, size), Image.LANCZOS).save(path)
    print("  %s (%dx%d)" % (path, size, size))


def main():
    glifo = disegna_portafoglio(scala=1.0)
    glifo_adattivo = disegna_portafoglio(scala=0.62)
    nero = su_nero(glifo)
    nero_rotondo = ritaglio_rotondo(nero)

    print("Android - icone legacy (quadrate e rotonde):")
    densita = [
        ("mipmap-mdpi", 48),
        ("mipmap-hdpi", 72),
        ("mipmap-xhdpi", 96),
        ("mipmap-xxhdpi", 144),
        ("mipmap-xxxhdpi", 192),
    ]
    base = os.path.join(ROOT, "androidApp", "src", "main", "res")
    for cartella, size in densita:
        salva(nero, os.path.join(base, cartella, "ic_launcher.png"), size)
        salva(nero_rotondo, os.path.join(base, cartella, "ic_launcher_round.png"), size)

    print("Android - livello adattivo (primo piano trasparente):")
    salva(
        glifo_adattivo,
        os.path.join(base, "drawable", "ic_launcher_foreground.png"),
        432,
    )

    print("Desktop:")
    dres = os.path.join(ROOT, "desktopApp", "src", "main", "resources")
    salva(nero, os.path.join(dres, "icon.png"), 512)
    salva(nero, os.path.join(dres, "icon_128.png"), 128)
    salva(nero, os.path.join(dres, "icon_32.png"), 32)

    ico_taglie = [16, 24, 32, 48, 64, 128, 256]
    ico_path = os.path.join(dres, "icon.ico")
    nero.resize((256, 256), Image.LANCZOS).save(
        ico_path, format="ICO", sizes=[(s, s) for s in ico_taglie]
    )
    print("  %s (%s)" % (ico_path, ico_taglie))


if __name__ == "__main__":
    main()
