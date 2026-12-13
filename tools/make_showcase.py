"""
Makes the demo library used for store screenshots: made-up artists and albums, abstract cover
art drawn here, soft generated chords for audio, and original synced lyrics. Nothing in it is
anyone else's work, so it can be shown on the Play listing without rights issues.

    python tools/make_showcase.py <path-to-ffmpeg> <output-dir>

Then push it to the phone's storage as a top-level folder of its own, so it can be included
on its own (the whole process is in tools/SCREENSHOTS.md):

    adb push "<output-dir>/Refrain Demo" /sdcard/

Every name here is invented. Cover art: geometric patterns computed per pixel (ffmpeg geq).
Audio: sine chords with slow swells (ffmpeg aevalsrc). Lyrics: written for this file.
"""
import os
import random
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

FFMPEG, OUT = sys.argv[1], sys.argv[2]
ROOT = os.path.join(OUT, "Refrain Demo")


def hex_rgb(h):
    h = h.lstrip("#")
    return [int(h[i:i + 2], 16) for i in (0, 2, 4)]


# --- Cover art: a pattern value p in 0..1 mixes two colors; some styles add a shape in a third.

PATTERNS = {
    # Vertical gradient with a low sun.
    "sun": ("Y/H", "lte(hypot(X-W*0.5,Y-H*0.62),W*0.2)"),
    # Concentric rings.
    "rings": ("0.5+0.5*sin(hypot(X-W*0.5,Y-H*0.5)/26)", None),
    # Diagonal bands over a gradient.
    "stripes": ("0.55*gt(sin((X+Y)/38),0.2)+0.45*Y/H", None),
    # Layered waves.
    "waves": ("lt(Y,H*0.42+46*sin(X/110))*0.35+lt(Y,H*0.62+38*sin(X/80+1.3))*0.35+0.3*(1-Y/H)", None),
    # A grid of dots.
    "dots": ("0.75*Y/H", "lte(hypot(mod(X,120)-60,mod(Y,120)-60),20)"),
    # A soft glow from one corner.
    "glow": ("min(1,hypot(X-W*0.2,Y-H*0.25)/(W*0.95))", "lte(abs(hypot(X-W*0.2,Y-H*0.25)-W*0.42),5)"),
    # Blocks in a gradient.
    "blocks": ("0.6*X/W+0.4*gt(mod(floor(X/200)+floor(Y/200),2),0)", None),
    # Arcs rising from the bottom.
    "arcs": ("0.5+0.5*sin(hypot(X-W*0.5,Y-H*1.05)/34)", "lte(hypot(X-W*0.5,Y-H*1.05),W*0.34)"),
}


def cover(path, style, c0, c1, c2):
    p, shape = PATTERNS[style]
    a, b, c = hex_rgb(c0), hex_rgb(c1), hex_rgb(c2)

    def channel(i):
        mix = f"({a[i]}*(1-({p}))+{b[i]}*({p}))"
        return f"if({shape},{c[i]},{mix})" if shape else mix

    expr = f"r='{channel(0)}':g='{channel(1)}':b='{channel(2)}'"
    run(["-f", "lavfi", "-i", "color=black:s=1200x1200,format=rgb24", "-vf", f"geq={expr},noise=alls=6:allf=t",
         "-frames:v", "1", path])


# --- Audio: a slowly swelling chord, different for every song.

NOTE = {"C": 261.63, "D": 293.66, "E": 329.63, "F": 349.23, "G": 392.00, "A": 440.00, "B": 493.88}
CHORDS = [(0, 4, 7), (0, 3, 7), (0, 4, 7, 11), (0, 3, 7, 10), (0, 5, 7), (0, 4, 9)]


def audio_expr(root, chord, rate):
    voices = []
    for k, semis in enumerate(chord):
        f = root * 2 ** (semis / 12) / 2
        voices.append(f"0.05*sin(2*PI*{f:.3f}*t+{k})*(0.6+0.4*sin(2*PI*{rate:.3f}*t+{k}))")
    mono = "+".join(voices)
    # Fade in and out over 3 s so it doesn't click.
    env = "min(1,t/3)*min(1,(D-t)/3)"
    return mono, env


def song(path, tags, art, seconds, lyrics, sound):
    root, chord, rate = sound
    mono, env = audio_expr(root, chord, rate)
    env = env.replace("D", str(seconds))
    expr = f"({mono})*{env}"
    args = ["-f", "lavfi", "-i", f"aevalsrc=exprs='{expr}|{expr}':s=44100:d={seconds}",
            "-i", art, "-map", "0:a", "-map", "1:v", "-c:v", "mjpeg", "-disposition:v", "attached_pic",
            "-c:a", "aac", "-b:a", "64k"]
    for k, v in tags.items():
        args += ["-metadata", f"{k}={v}"]
    if lyrics:
        args += ["-metadata", f"lyrics={lyrics}"]
    run(args + [path])


def run(args):
    subprocess.run([FFMPEG, "-hide_banner", "-loglevel", "error", "-y", *args], check=True)


def lrc(lines):
    """[(seconds, text)] -> LRC text."""
    return "\n".join(f"[{int(t // 60):02d}:{t % 60:05.2f}]{text}" for t, text in lines)


# --- Lyrics, written for this demo.

LANTERNLIGHT = lrc([
    (12.0, "We folded paper into light"),
    (17.5, "And let it drift above the bay"),
    (23.0, "You said the river knows the way"),
    (28.5, "So we just let it float away"),
    (35.0, ""),
    (38.0, "Hold on to the little things"),
    (43.5, "The porch light and the evening rain"),
    (49.0, "Every lantern that we send"),
    (54.5, "Comes back around to us again"),
    (61.0, ""),
    (64.0, "Lanternlight, lanternlight"),
    (69.0, "Carry us across the night"),
    (74.5, "Every color, every glow"),
    (80.0, "Shows us where we're meant to go"),
    (87.0, ""),
    (92.0, "The city hums a lullaby"),
    (97.5, "The streets are gold from end to end"),
    (103.0, "And if the wind should change its mind"),
    (108.5, "We'll fold another one, my friend"),
    (115.0, ""),
    (118.0, "Lanternlight, lanternlight"),
    (123.0, "Carry us across the night"),
    (128.5, "Every color, every glow"),
    (134.0, "Shows us where we're meant to go"),
])

NORTHERN_WIRE = lrc([
    (8.0, "Static on the northern wire"),
    (13.0, "A signal from the frozen shore"),
    (18.5, "I hear you in the falling snow"),
    (24.0, "Like I never heard before"),
    (31.0, ""),
    (34.0, "Turn the dial, find the sound"),
    (39.5, "Somewhere out there, safe and sound"),
])

SALT_AND_CEDAR = lrc([
    (10.0, "Salt and cedar on your coat"),
    (15.5, "The harbor bells are ringing slow"),
    (21.0, "We'll sail out when the morning comes"),
    (26.5, "And tell the gulls where we will go"),
    (33.0, ""),
    (36.0, "Oh, the tide will turn for us"),
    (41.5, "The tide will turn for us"),
])

# --- The library: artist, album, year, genre, cover style and colors, songs (title, m:ss, lyrics).

ALBUMS = [
    ("Juniper Vale", "Paper Lanterns", 2024, "Indie Pop", ("sun", "#F6B26B", "#C2504A", "#FFE9C7"), [
        ("Opening Night", "3:41"), ("Lanternlight", "4:12", LANTERNLIGHT), ("Porch Light Summer", "3:28"),
        ("Folded Maps", "3:55"), ("Riverwide", "4:36"), ("Kite Season", "3:07"), ("Evening Rain", "4:20"),
        ("Back Around Again", "5:02"),
    ]),
    ("Juniper Vale", "Low Tide Radio", 2021, "Indie Pop", ("waves", "#0E7C7B", "#17BEBB", "#D4F4DD"), [
        ("Low Tide Radio", "3:33"), ("Sea Glass", "3:58"), ("Signal Fire", "4:14"), ("Undertow", "3:46"),
        ("Coastline Static", "4:02"), ("Goodnight, Harbor", "4:48"),
    ]),
    ("Juniper Vale", "First Light", 2019, "Indie Pop", ("glow", "#F7C6D9", "#8E3B6B", "#FFF1F7"), [
        ("First Light", "3:12"), ("Dandelion Clock", "3:39"), ("Paper Boats", "2:58"), ("Morning Again", "4:05"),
    ]),
    ("The Quiet Engines", "Northbound", 2023, "Post-Rock", ("rings", "#16324F", "#5DA9E9", "#FFFFFF"), [
        ("Northbound", "6:42", None), ("Northern Wire", "5:18", NORTHERN_WIRE), ("Aurora Freight", "7:05"),
        ("Snowline", "4:51"), ("Coldwater Bridge", "6:10"), ("The Long Dark", "8:02"), ("Arrivals", "5:36"),
    ]),
    ("Mara Ilse", "Saltwater Hymns", 2025, "Folk", ("stripes", "#2F5D50", "#A3C9A8", "#F1F7ED"), [
        ("Salt and Cedar", "3:44", SALT_AND_CEDAR), ("Harbor Bells", "3:21"), ("The Keeper's Daughter", "4:33"),
        ("Driftwood Psalm", "3:52"), ("Fog Over Fairhaven", "4:16"), ("Lantern Room", "3:37"),
        ("Brine and Bone", "4:09"), ("Homeward", "5:11"),
    ]),
    ("Halden Moss", "Glasshouse", 2026, "Electronic", ("dots", "#3A1C71", "#D76D77", "#FFAF7B"), [
        ("Glasshouse", "4:24"), ("Prism Weather", "3:58"), ("Hothouse Bloom", "5:03"), ("Condensation", "4:37"),
        ("Fern Logic", "3:49"), ("Afterglow Machine", "5:26"), ("Greenroom", "4:11"),
    ]),
    ("Orbit Lane", "Small Hours", 2022, "Jazz", ("glow", "#0B1D3A", "#E0A458", "#F4D58D"), [
        ("Small Hours", "5:14"), ("Blue Lamp", "4:48"), ("Night Bus to Nowhere", "6:02"), ("Ashtray Moon", "4:26"),
        ("Last Call Waltz", "5:37"), ("Streetlight Ballad", "4:55"),
    ]),
    ("Velvet Arcade", "Neon Weather", 2025, "Synthwave", ("waves", "#2B0F54", "#FF2E97", "#00E5FF"), [
        ("Neon Weather", "4:08"), ("Chrome Horizon", "4:33"), ("Midnight Drive", "3:57"), ("Arcade Heart", "4:21"),
        ("Laserlight", "3:44"), ("Rain on the Overpass", "5:06"), ("Static Bloom", "4:15"), ("Sunset Protocol", "5:29"),
    ]),
    ("Ines Okafor", "Field Notes", 2024, "Soul", ("blocks", "#5B5F23", "#E3B23C", "#F7E8C3"), [
        ("Field Notes", "3:52"), ("Sunday Kitchen", "4:07"), ("Honey and Thyme", "3:36"), ("Slow Burn", "4:44"),
        ("Letters Home", "3:59"), ("Golden Hour", "4:22"), ("Wildflower", "3:47"),
    ]),
    ("Copper Fields", "Long Exposure", 2020, "Alternative", ("arcs", "#2D1E2F", "#C97B63", "#F5D6BA"), [
        ("Long Exposure", "3:48"), ("Dust Jacket", "3:16"), ("Overpass", "4:02"), ("Polaroid Weather", "3:34"),
        ("Rust Belt Hymn", "4:51"), ("Darkroom", "5:08"),
    ]),
]


def seconds(mss):
    m, s = mss.split(":")
    return int(m) * 60 + int(s)


def make_album(album):
    artist, name, year, genre, (style, c0, c1, c2), tracks = album
    rng = random.Random(f"{artist}/{name}")  # each album sounds the same every run
    folder = os.path.join(ROOT, artist, name)
    os.makedirs(folder, exist_ok=True)
    paths = [os.path.join(folder, f"{n:02d} {t[0]}.m4a") for n, t in enumerate(tracks, 1)]
    art = os.path.join(folder, "cover.png")
    cover(art, style, c0, c1, c2)
    for n, (track, path) in enumerate(zip(tracks, paths), 1):
        title, length = track[0], track[1]
        lyrics = track[2] if len(track) > 2 else None
        sound = NOTE[rng.choice(list(NOTE))], rng.choice(CHORDS), rng.uniform(0.05, 0.2)  # drawn even when skipped
        if os.path.exists(path):
            continue  # made on an earlier run
        tags = dict(title=title, artist=artist, album_artist=artist, album=name, genre=genre,
                    date=str(year), track=f"{n}/{len(tracks)}", disc="1/1")
        song(path + ".part.m4a", tags, art, seconds(length), lyrics, sound)
        os.replace(path + ".part.m4a", path)
        print("made", artist, "-", name, "-", title, flush=True)
    os.remove(art)  # embedded in every song; a loose image would show up in some galleries


def main():
    os.makedirs(ROOT, exist_ok=True)
    # Albums in parallel: each song is one ffmpeg process, mostly busy computing the audio.
    with ThreadPoolExecutor(max_workers=os.cpu_count() or 4) as pool:
        list(pool.map(make_album, ALBUMS))


main()
