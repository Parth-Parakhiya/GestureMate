"""Compose Play Store screenshots: a caption over a phone screen on GestureMate's light background.

Play wants phone screenshots at 16:9 or 9:16, so each raw emulator capture (1080x2400) is
framed on a 1080x1920 card. The status bar is cropped off; the phone runs off the bottom.

Usage (from the repo root):
    python tools/store_screenshots.py build/screenshots-raw store/screenshots [locale ...]
Raw captures (tools/capture_screenshots.sh) are expected as <raw dir>/<locale>/<name>.png, with the
names in SHOTS below; the cards are written to <out dir>/<locale>/<n>-<name>.png. Locales are the
Play listing folders (en-US, de-DE, ...); none given means all of them.
"""
import os
import shutil
import subprocess
import sys
import tempfile

from PIL import Image, ImageDraw, ImageFilter, ImageFont

FONTS = "C:/Windows/Fonts"
W, H = 1080, 1920
STATUS_BAR_PX = 130
# (raw capture name, output file name, status-bar rows to crop). The island stack opens over the
# status bar, so its card tops would be cut by the usual crop. The privacy note is the last thing
# on the home page, below what the card shows, so that capture starts lower down the page.
SHOTS = [
    ("welcome", "1-double-tap", STATUS_BAR_PX),
    ("home", "2-home", STATUS_BAR_PX),
    ("motion", "3-motion", STATUS_BAR_PX),
    ("stack", "4-island-stack", 0),
    ("panel", "5-shortcuts-panel", STATUS_BAR_PX),
    ("bubble", "6-floating-button", STATUS_BAR_PX),
    ("edge", "7-edge-handles", STATUS_BAR_PX),
    ("privacy", "8-privacy", 500),
]

# Captions per Play listing locale, in the order of SHOTS. Wording follows the app's own feature
# names (res/values-xx) and the store listings. Two lines each.
CAPTIONS = {
    "en-US": [
        "Double-tap to lock\nyour phone",
        "All your gestures\nin one place",
        "Chop, twist, back tap\nand more",
        "The island: music, timers\nand widgets in a stack",
        "Your shortcuts,\none swipe away",
        "Hold the floating button\nfor its menu",
        "Edge handles you can\nplace anywhere",
        "Private by design.\nNo internet access.",
    ],
    "de-DE": [
        "Doppeltippen zum\nSperren des Handys",
        "Alle Gesten\nan einem Ort",
        "Hacken, Drehen, Rückseite\ntippen und mehr",
        "Die Insel: Musik, Timer\nund Widgets im Stapel",
        "Deine Verknüpfungen,\neinen Wisch entfernt",
        "Schwebende Taste halten\nfür ihr Menü",
        "Randgesten: Griffe\nplatzierst du frei",
        "Privat von Haus aus.\nKein Internetzugriff.",
    ],
    "es-ES": [
        "Doble toque para\nbloquear el móvil",
        "Todos tus gestos\nen un solo lugar",
        "Golpe doble, girar, toque\ntrasero y más",
        "La isla: música, temporizador\ny widgets en una pila",
        "Tus accesos directos,\na un deslizamiento",
        "Mantén pulsado el botón\nflotante para su menú",
        "Gestos en el borde:\ncolócalos donde quieras",
        "Privada por diseño.\nSin acceso a internet.",
    ],
    "fr-FR": [
        "Double appui pour\nverrouiller le téléphone",
        "Tous vos gestes\nau même endroit",
        "Hachage, torsion, appui\nau dos et plus",
        "L\u2019île : musique, minuteurs\net widgets en pile",
        "Vos raccourcis,\nà un balayage",
        "Maintenez le bouton flottant\npour son menu",
        "Gestes sur les bords :\nplacez-les où vous voulez",
        "Confidentialité par conception.\nSans accès à internet.",
    ],
    "hi-IN": [
        "डबल-टैप करके अपना\nफ़ोन लॉक करें",
        "आपके सभी जेस्चर\nएक ही जगह",
        "चॉप, घुमाना, पीछे टैप\nऔर बहुत कुछ",
        "आइलैंड: संगीत, टाइमर\nऔर विजेट एक स्टैक में",
        "आपके शॉर्टकट,\nबस एक स्वाइप दूर",
        "फ़्लोटिंग बटन दबाए रखें\nऔर मेनू पाएं",
        "किनारे के जेस्चर:\nहैंडल कहीं भी रखें",
        "डिज़ाइन से ही निजी।\nइंटरनेट एक्सेस नहीं।",
    ],
    "ja-JP": [
        "ダブルタップで\nスマホをロック",
        "すべてのジェスチャーを\nひとつの場所に",
        "チョップ、ひねり、背面タップ\nなど多彩に",
        "アイランドに音楽・タイマー・\nウィジェットを重ねて表示",
        "ショートカットは\nスワイプひとつで",
        "フローティング ボタンを\n長押しでメニュー",
        "端のジェスチャー\nハンドルは好きな位置に",
        "プライバシー重視の設計。\nインターネット権限なし。",
    ],
    "pt-BR": [
        "Toque duplo para\nbloquear o celular",
        "Todos os seus gestos\nem um só lugar",
        "Golpe duplo, girar, toque na\ntraseira e mais",
        "A ilha: música, timers\ne widgets em pilha",
        "Seus atalhos,\na um deslize",
        "Segure o botão flutuante\npara abrir o menu",
        "Gestos na borda:\nposicione onde quiser",
        "Privado por design.\nSem acesso à internet.",
    ],
}

# Caption font per locale: (file, collection index, extra stroke to thicken a regular face).
# Segoe UI has no Devanagari or Japanese glyphs; Nirmala UI and Yu Gothic do.
FONT_DEFAULT = ("segoeuib.ttf", 0, 0)
FONT_BY_LOCALE = {"ja-JP": ("YuGothB.ttc", 0, 0)}
CAPTION_PX, CAPTION_MAX_W = 76, 980
# Devanagari needs shaping (vowel signs are reordered), which Pillow only does with libraqm, absent from
# its Windows wheels. Those locales' captions are drawn by a headless browser instead.
BROWSER_CAPTION = {"hi-IN": "Nirmala UI"}
BROWSERS = ["C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe",
            "C:/Program Files/Microsoft/Edge/Application/msedge.exe",
            "C:/Program Files/Google/Chrome/Application/chrome.exe",
            "C:/Program Files (x86)/Google/Chrome/Application/chrome.exe"]


def browser_caption(locale, caption):
    """The caption as a transparent RGBA image (W x 300), rendered by headless Edge or Chrome."""
    exe = next((b for b in BROWSERS if os.path.exists(b)), None)
    if exe is None:
        sys.exit("%s captions need Edge or Chrome (headless) to shape the text; install one or add its path to BROWSERS" % locale)
    lines = "<br>".join(caption.split("\n"))
    html = ("<meta charset=utf-8><body style='margin:0;background:transparent;width:%dpx;height:300px;"
            "text-align:center;font:bold %dpx/1.25 %s;color:#1f2140;padding-top:0'>%s" %
            (W, CAPTION_PX, BROWSER_CAPTION[locale], lines))
    with tempfile.TemporaryDirectory() as tmp:
        page, png = os.path.join(tmp, "c.html"), os.path.join(tmp, "c.png")
        open(page, "w", encoding="utf-8").write(html)
        # A fresh profile: without one the browser can hand the page to an already-running Edge or Chrome
        # and exit without writing a screenshot.
        run = subprocess.run([exe, "--headless", "--disable-gpu", "--hide-scrollbars", "--no-first-run",
                              "--user-data-dir=" + os.path.join(tmp, "profile"), "--default-background-color=00000000",
                              "--window-size=%d,300" % W, "--screenshot=" + png, "file:///" + page.replace("\\", "/")],
                             capture_output=True, timeout=120)
        if not os.path.exists(png):
            sys.exit("%s did not write the %s caption: %s" % (os.path.basename(exe), locale, run.stderr.decode(errors="replace")[-300:]))
        return Image.open(png).convert("RGBA")

PHONE_W, PHONE_TOP, BEZEL, RADIUS = 860, 440, 22, 76


def background():
    img = Image.new("RGB", (W, H))
    px = img.load()
    a, b = (255, 255, 255), (232, 234, 253)
    for y in range(H):
        for x in range(W):
            t = min(1.0, max(0.0, (x / W) * 0.45 + (y / H) * 0.55))
            px[x, y] = tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))
    return img.convert("RGBA")


def caption_font(locale, caption, d):
    """The locale's font at 76 px, shrunk until the widest line fits the card."""
    name, index, stroke = FONT_BY_LOCALE.get(locale, FONT_DEFAULT)
    size = CAPTION_PX
    while True:
        font = ImageFont.truetype(os.path.join(FONTS, name), size, index=index)
        if d.multiline_textbbox((0, 0), caption, font=font, stroke_width=stroke, spacing=14)[2] <= CAPTION_MAX_W or size <= 48:
            return font, stroke
        size -= 2


def compose(raw_path, caption, bg, locale, crop_top):
    img = bg.copy()
    d = ImageDraw.Draw(img)
    if locale in BROWSER_CAPTION:
        img.alpha_composite(browser_caption(locale, caption), (0, 130))
    else:
        font, stroke = caption_font(locale, caption, d)
        d.multiline_text((W // 2, 150), caption, font=font, fill=(31, 33, 64), anchor="ma", align="center",
                         spacing=14, stroke_width=stroke, stroke_fill=(31, 33, 64))

    shot = Image.open(raw_path).convert("RGBA")
    shot = shot.crop((0, crop_top, shot.width, shot.height))
    sw = PHONE_W - 2 * BEZEL
    shot = shot.resize((sw, round(shot.height * sw / shot.width)), Image.LANCZOS)
    x0 = (W - PHONE_W) // 2
    ph = shot.height + 2 * BEZEL

    shadow = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([x0, PHONE_TOP + 18, x0 + PHONE_W, PHONE_TOP + 18 + ph],
                                             radius=RADIUS, fill=(40, 44, 110, 80))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(30)))
    body = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(body).rounded_rectangle([x0, PHONE_TOP, x0 + PHONE_W, PHONE_TOP + ph],
                                           radius=RADIUS, fill=(30, 32, 52, 255))
    img.alpha_composite(body)
    mask = Image.new("L", shot.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, shot.width - 1, shot.height - 1], radius=RADIUS - BEZEL, fill=255)
    img.paste(shot, (x0 + BEZEL, PHONE_TOP + BEZEL), mask)
    return img.convert("RGB")


if __name__ == "__main__":
    raw_dir, out_dir = sys.argv[1], sys.argv[2]
    bg = background()
    for loc, caps in CAPTIONS.items():
        assert len(caps) == len(SHOTS), "%s has %d captions for %d shots" % (loc, len(caps), len(SHOTS))
    for locale in sys.argv[3:] or list(CAPTIONS):
        os.makedirs(os.path.join(out_dir, locale), exist_ok=True)
        for (raw, name, crop_top), caption in zip(SHOTS, CAPTIONS[locale]):
            card = compose(os.path.join(raw_dir, locale, raw + ".png"), caption, bg, locale, crop_top)
            card.save(os.path.join(out_dir, locale, name + ".png"))
            print("wrote", locale, name)
