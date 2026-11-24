# -*- coding: utf-8 -*-
"""Disegna l'icona del portafoglio - un contorno bianco su nero, nello
stile scelto da chi usa l'app - a piena risoluzione, supersamplata per bordi
puliti, e la esporta in tutte le taglie che servono ad Android (icone legacy
quadrate, rotonde, e il livello adattivo) e a Desktop/Windows (PNG e ICO
multi-risoluzione).
"""
import os
from PIL import Image, ImageDraw

S = 4  # fattore di supersampling
N = 1000 * S

WHITE = (255, 255, 255, 255)
BLACK_OPAQUE = (0, 0, 0, 255)
TRANSPARENT = (0, 0, 0, 0)

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def disegna_portafoglio(scala=1.0):
    """Il contorno del portafoglio, bianco su sfondo trasparente.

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

    stroke = int(round(r(42)))

    def punto(xy, raggio):
        d.ellipse((xy[0] - raggio, xy[1] - raggio, xy[0] + raggio, xy[1] + raggio), fill=WHITE)

    # Corpo principale: solo il contorno, non riempito.
    d.rounded_rectangle(
        (p(140), p(330), p(790), p(740)), radius=r(45), outline=WHITE, width=stroke,
    )

    # Il lembo che sale diagonale a sinistra e ridiscende fino all'angolo in
    # alto a destra del corpo: e' la sagoma "a busta" che rende la figura
    # riconoscibile come portafoglio e non come un rettangolo qualunque.
    lembo = [(p(150), p(345)), (p(115), p(225)), (p(300), p(150)), (p(790), p(345))]
    d.line(lembo, fill=WHITE, width=stroke, joint="curve")
    for pt in lembo:
        punto(pt, stroke / 2)

    # La tasca/fermaglio che sporge a destra, con il bottone al centro.
    d.rounded_rectangle(
        (p(660), p(455), p(870), p(610)), radius=r(30), outline=WHITE, width=stroke,
    )
    cx, cy, cr = p(765), p(532), r(38)
    d.ellipse((cx - cr, cy - cr, cx + cr, cy + cr), outline=WHITE, width=stroke)
    dr = r(11)
    d.ellipse((cx - dr, cy - dr, cx + dr, cy + dr), fill=WHITE)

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
    src_path = os.path.join(ROOT, "icona.png")
    if not os.path.exists(src_path):
        raise FileNotFoundError("File icona.png non trovato in: " + src_path)

    nero = Image.open(src_path).convert("RGBA")
    nero_rotondo = ritaglio_rotondo(nero)

    # Il glifo per l'icona adattiva di Android:
    # Il canvas completo e' 108dp (432x432 px a xxxhdpi), ma la maschera
    # visibile del launcher e' solo il 66-72dp centrale (288x288 px).
    # Scaliamo il glifo a circa 204px (~51dp) in modo che sia perfettamente
    # centrato, proporzionato e non venga tagliato dalle maschere rotonde o squircle.
    alpha = nero.convert("L")
    bbox = alpha.getbbox()
    if not bbox:
        raise ValueError("Nessun pixel visibile trovato in icona.png!")
    glyph = Image.new("RGBA", nero.size, (255, 255, 255, 255))
    glyph.putalpha(alpha)
    glyph_crop = glyph.crop(bbox)
    gw, gh = glyph_crop.size

    target_w = 204
    target_h = int(round(gh * (target_w / gw)))
    scaled = glyph_crop.resize((target_w, target_h), Image.LANCZOS)

    glifo_adattivo = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
    x = (432 - target_w) // 2
    y = (432 - target_h) // 2
    glifo_adattivo.paste(scaled, (x, y), scaled)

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
