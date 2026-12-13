"""
Generates a small library of tagged test tones that exercise Refrain's library engine:
every container format Android plays, missing tags, a two-disc album, an untagged
compilation, accents, and embedded artwork.

    python tools/make_fixtures.py <path-to-ffmpeg> <output-dir>

Push the output folder to the phone (see tools/push_fixtures.sh), turn it on in
Settings > Music folders, and compare with EXPECTED below.
"""
import os
import subprocess
import sys

FFMPEG, OUT = sys.argv[1], sys.argv[2]

ARTIST = "Refrain Fixtures"

# (relative path, tags or None for no tags at all, embed cover?)
TRACKS = [
    # One album, five formats: should group into a single album with 5 tracks.
    ("Format Test (2026)/01 - MP3 Track.mp3", dict(title="MP3 Track", artist=ARTIST, album_artist=ARTIST, album="Format Test", track="1/5", disc="1/1", date="2026"), True),
    ("Format Test (2026)/02 - M4A Track.m4a", dict(title="M4A Track", artist=ARTIST, album_artist=ARTIST, album="Format Test", track="2/5", disc="1/1", date="2026"), True),
    ("Format Test (2026)/03 - FLAC Track.flac", dict(title="FLAC Track", artist=ARTIST, album_artist=ARTIST, album="Format Test", track="3/5", disc="1/1", date="2026"), True),
    ("Format Test (2026)/04 - Opus Track.opus", dict(title="Opus Track", artist=ARTIST, album_artist=ARTIST, album="Format Test", track="4/5", disc="1/1", date="2026"), False),
    ("Format Test (2026)/05 - OGG Track.ogg", dict(title="OGG Track", artist=ARTIST, album_artist=ARTIST, album="Format Test", track="5/5", disc="1/1", date="2026"), False),
    # Two discs in two folders: one album, disc 1 before disc 2.
    ("Two Disc Set/CD1/01 - Disc One Opener.flac", dict(title="Disc One Opener", artist=ARTIST, album_artist=ARTIST, album="Two Disc Set", track="1", disc="1/2", date="2024"), True),
    ("Two Disc Set/CD2/01 - Disc Two Opener.flac", dict(title="Disc Two Opener", artist=ARTIST, album_artist=ARTIST, album="Two Disc Set", track="1", disc="2/2", date="2024"), True),
    # No tags at all: title, album and year come from the file and folder names.
    ("Untagged Album (2019)/01 - No Tags At All.mp3", None, False),
    # Compilation without an album-artist tag: belongs to Various Artists.
    ("Fixture Compilation/01 - First Guest.mp3", dict(title="First Guest", artist="Guest One", album="Fixture Compilation", track="1"), False),
    ("Fixture Compilation/02 - Second Guest.mp3", dict(title="Second Guest", artist="Guest Two", album="Fixture Compilation", track="2"), False),
    # Accents: searching "olafur" or "ca plane" must find these.
    ("Ólafur Fixture/01 - Ça plane.m4a", dict(title="Ça plane", artist="Ólafur Fixture", album_artist="Ólafur Fixture", album="Été", track="1", date="2020"), False),
]

EXPECTED = """
Artists: Guest One/Guest Two do NOT appear as artists; "Various Artists", "Refrain Fixtures", "Ólafur Fixture", "Unknown artist" do.
Refrain Fixtures: Format Test (2026, 5 songs, art), Two Disc Set (2024, 2 songs, disc 1 first, art).
Unknown artist: Untagged Album (2019) with "No Tags At All".
Various Artists: Fixture Compilation (2 songs).
Search "olafur" -> Ólafur Fixture; "ca plane" -> Ça plane.
"""

CODECS = {
    ".mp3": ["-c:a", "libmp3lame", "-b:a", "128k", "-id3v2_version", "3"],
    ".m4a": ["-c:a", "aac", "-b:a", "128k"],
    ".flac": ["-c:a", "flac"],
    ".opus": ["-c:a", "libopus", "-b:a", "96k"],
    ".ogg": ["-c:a", "libvorbis", "-q:a", "4"],
}


def run(args):
    subprocess.run([FFMPEG, "-hide_banner", "-loglevel", "error", "-y", *args], check=True)


def main():
    cover = os.path.join(OUT, "_cover.png")
    os.makedirs(OUT, exist_ok=True)
    run(["-f", "lavfi", "-i", "color=c=0x415F91:s=600x600", "-frames:v", "1", cover])
    for i, (rel, tags, art) in enumerate(TRACKS):
        path = os.path.join(OUT, rel)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        ext = os.path.splitext(rel)[1]
        args = ["-f", "lavfi", "-i", f"sine=frequency={220 + 40 * i}:duration=5"]
        if art:
            args += ["-i", cover, "-map", "0:a", "-map", "1:v", "-c:v", "png" if ext != ".mp3" else "mjpeg",
                     "-disposition:v", "attached_pic"]
        args += CODECS[ext]
        if tags is None:
            args += ["-map_metadata", "-1"]
        else:
            for k, v in tags.items():
                args += ["-metadata", f"{k}={v}"]
        run(args + [path])
        print("made", rel)
    os.remove(cover)
    print(EXPECTED)


main()
