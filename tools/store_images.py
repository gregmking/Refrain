"""
Frames raw phone screenshots for the Play listing and README, and draws the feature graphic.

    python tools/store_images.py <path-to-ffmpeg> <raw-screenshots-dir>

The raw dir holds full-screen captures named as in SHOTS below (adb exec-out screencap -p).
Play wants a long side at most twice the short side, which a modern phone's screen isn't, so
each capture is shown as the top of a phone, under a caption, on a 1080x1920 card. Output goes
straight to fastlane/metadata/android/en-US/images/ (the README uses the same files).
"""
import os
import subprocess
import sys

FFMPEG, RAW = sys.argv[1], sys.argv[2]
HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(HERE)
FONT = os.path.join(REPO, "app", "src", "main", "res", "font", "google_sans_flex.ttf")
IMAGES = os.path.join(REPO, "fastlane", "metadata", "android", "en-US", "images")
BACKGROUND = "0x2E2470"
CAPTION = "0xE9E4FF"

# (raw file, caption, output name)
SHOTS = [
    ("now_playing.png", "Made for your music", "1.png"),
    ("albums.png", "Your whole library", "2.png"),
    ("lyrics.png", "Synced lyrics", "3.png"),
    ("artist.png", "Every artist, every album", "4.png"),
    ("album.png", "Albums in their own colors", "5.png"),
    ("search.png", "Find anything fast", "6.png"),
    ("settings.png", "Crossfade and more", "7.png"),
]

PHONE_W, PHONE_TOP, RADIUS = 860, 404, 72


def ff_path(p):
    # ffmpeg filter arguments need the drive colon escaped.
    return p.replace("\\", "/").replace(":", "\\:")


def run(args):
    subprocess.run([FFMPEG, "-hide_banner", "-loglevel", "error", "-y", *args], check=True)


def rounded_top_mask(w, h, r):
    corner = (f"if(lt(X,{r})*lt(Y,{r}),255*lte(hypot({r}-X,{r}-Y),{r}),"
              f"if(gt(X,{w}-{r})*lt(Y,{r}),255*lte(hypot(X-({w}-{r}),{r}-Y),{r}),255))")
    return f"color=white:s={w}x{h},format=gray,geq=lum='{corner}'"


def rounded_mask(w, h, r):
    inside = (f"lte(hypot(max(0,max({r}-X,X-({w}-1-{r}))),max(0,max({r}-Y,Y-({h}-1-{r})))),{r})")
    return f"color=white:s={w}x{h},format=gray,geq=lum='255*{inside}'"


def card(raw, caption, out):
    h = 1920 - PHONE_TOP
    font = ff_path(FONT)
    text = caption.replace("'", "’").replace(":", "\\:")
    graph = (
        f"[0:v]scale={PHONE_W}:-1,crop={PHONE_W}:{h}:0:0,format=rgba[shot];"
        f"{rounded_top_mask(PHONE_W, h, RADIUS)}[mask];"
        f"[shot][mask]alphamerge[phone];"
        f"color={BACKGROUND}:s=1080x1920,format=rgba[bg];"
        f"[bg][phone]overlay=(W-w)/2:{PHONE_TOP}[framed];"
        f"[framed]drawtext=fontfile='{font}':text='{text}':fontsize=78:fontcolor={CAPTION}:"
        f"borderw=2:bordercolor={CAPTION}:x=(w-text_w)/2:y=178,format=rgb24"
    )
    run(["-i", raw, "-filter_complex", graph, "-frames:v", "1", out])


def feature_graphic(raw, out):
    """1024x500: icon, name and tagline on the left; the top of Now Playing on the right."""
    icon = os.path.join(IMAGES, "icon.png")
    font = ff_path(FONT)
    w, top, r = 300, 56, 40
    h = 500 - top
    graph = (
        f"[0:v]scale={w}:-1,crop={w}:{h}:0:0,format=rgba[shot];"
        f"{rounded_top_mask(w, h, r)}[mask];[shot][mask]alphamerge[phone];"
        f"[1:v]scale=96:96,format=rgba[iconsq];"
        f"{rounded_mask(96, 96, 22)}[iconmask];[iconsq][iconmask]alphamerge[icon];"
        f"color={BACKGROUND}:s=1024x500,format=rgba[bg];"
        f"[bg][phone]overlay=660:{top}[a];[a][icon]overlay=72:170[b];"
        f"[b]drawtext=fontfile='{font}':text='Refrain':fontsize=84:fontcolor=white:borderw=2:bordercolor=white:x=186:y=172,"
        f"drawtext=fontfile='{font}':text='A music player for your local files':fontsize=34:fontcolor={CAPTION}:x=72:y=300,"
        f"format=rgb24"
    )
    run(["-i", raw, "-i", icon, "-filter_complex", graph, "-frames:v", "1", out])


def main():
    shots = os.path.join(IMAGES, "phoneScreenshots")
    for name in os.listdir(shots):
        os.remove(os.path.join(shots, name))
    for raw, caption, out in SHOTS:
        card(os.path.join(RAW, raw), caption, os.path.join(shots, out))
        print("made", out, "-", caption)
    feature_graphic(os.path.join(RAW, "now_playing.png"), os.path.join(IMAGES, "featureGraphic.png"))
    print("made featureGraphic.png")


main()
