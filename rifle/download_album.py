"""Brings the owner's album into album/ of the drill library: videos at 720p, photos at most 2048 px. Run again to resume.

Needs curl, ffmpeg, ffprobe and Pillow. The album link is read from README.md of the drill library, never from this repository. Links of single files expire, so every pass lists the album again.
--list only prints what the album holds and fetches no picture or video.
"""
import concurrent.futures as cf
import csv
import datetime
import json
import os
import pathlib
import re
import shutil
import subprocess
import sys
import threading
import time
import urllib.parse

from PIL import Image

from paths import LIB, WORK

OUT = LIB / 'album'
MIN_FREE_GB = 12  # stop before the disk gets this full


def curl(*args):
    r = subprocess.run(['curl', '-s', '-m', '60', '--compressed', *args], capture_output=True, text=True, errors='replace')
    return r.stdout


def album_link():
    readme = LIB / 'README.md'
    found = re.search(r'https://photos\.app\.goo\.gl/\w+', readme.read_text()) if readme.exists() else None
    if not found:
        sys.exit('No album link. Write it into %s, which stays on your computer.' % readme)
    return found[0]


def listing():
    """Every file of the album, oldest first, named by its recording time as the drill library does."""
    link = album_link()
    page = curl('-L', link)
    final = curl('-IL', '-o', '/dev/null', '-w', '%{url_effective}', link)
    data = None
    for m in re.finditer(r'AF_initDataCallback\((\{.*?\})\);</script>', page, re.S):
        block = m[1]
        if "key: 'ds:1'" in block:
            data = json.loads(block[block.index('data:') + 5:block.rindex(', sideChannel')])
    items, token = list(data[1]), data[2]
    url = urllib.parse.urlparse(final)
    album, key = url.path.split('/')[-1], urllib.parse.parse_qs(url.query).get('key', [None])[0]
    while token:
        req = json.dumps([[['snAcKc', json.dumps([album, token, None, key]), None, 'generic']]])
        reply = curl('https://photos.google.com/_/PhotosUi/data/batchexecute?rpcids=snAcKc', '--data-urlencode', 'f.req=' + req)
        line = next((x for x in reply.splitlines() if 'snAcKc' in x), None)
        if not line:
            raise RuntimeError('the album listing stopped early')
        part = json.loads(json.loads(line)[0][2])
        items += part[1] or []
        token = part[2] if len(part) > 2 else None
    # names.csv holds the names that are already in use, so that a file keeps its name
    names = WORK / 'names.csv'
    kept = {r['id']: r['name'] for r in csv.DictReader(names.open())} if names.exists() else {}
    files, taken = [], set(kept.values())
    for x in sorted({x[0]: x for x in items}.values(), key=lambda x: (x[2], x[0])):
        video = next((e['76647426'] for e in x[3:] if isinstance(e, dict) and '76647426' in e), None)
        offset = x[4] if len(x) > 4 and isinstance(x[4], int) else 0
        name = kept.get(x[0])
        if not name:
            time_ = datetime.datetime.fromtimestamp((x[2] + offset) / 1000, datetime.timezone.utc).strftime('%Y-%m-%d_%H%M%S')
            name, n = time_, 1
            while name in taken:
                n += 1
                name = '%s_%d' % (time_, n)
            taken.add(name)
        files.append(dict(name=name, id=x[0], url=x[1][0], width=x[1][1], height=x[1][2],
                          seconds=round(video[0] / 1000, 1) if video else 0))
    return files


def target(f):
    return OUT / ('videos' if f['seconds'] else 'photos') / (f['name'] + ('.mp4' if f['seconds'] else '.jpg'))


def probe(path):
    r = subprocess.run(['ffprobe', '-v', 'error', '-select_streams', 'v:0', '-show_entries', 'stream=width,height:format=duration',
                        '-of', 'json', str(path)], capture_output=True, text=True)
    j = json.loads(r.stdout)
    return j['streams'][0]['width'], j['streams'][0]['height'], float(j['format']['duration'])


def whole_video(path, f):
    w, h, seconds = probe(path)
    enough = min(720, f['width'], f['height'])
    return min(w, h) >= enough and abs(seconds - f['seconds']) <= max(2.0, 0.02 * f['seconds'])


def whole_photo(path, f):
    with Image.open(path) as im:
        im.load()
    return True


def fetch(url, path):
    r = subprocess.run(['curl', '-sfL', '--connect-timeout', '30', '--speed-limit', '3000', '--speed-time', '60',
                        '-o', str(path), '-w', '%{http_code}', url], capture_output=True, text=True)
    return r.returncode == 0, r.stdout.strip()


def attempt(url, part, check, f):
    ok, code = fetch(url, part)
    if ok:
        try:
            if check(part, f):
                return True, code
        except Exception:
            pass
        code = 'not whole'
    part.unlink(missing_ok=True)
    return False, code


full = threading.Event()


def get(f):
    """Returns how the file was got, or None if it was not."""
    out = target(f)
    if out.exists():
        return 'kept'
    if full.is_set() or shutil.disk_usage(OUT).free < MIN_FREE_GB * 1e9:
        full.set()
        return None
    part = out.with_name(out.name + '.part')
    code = ''
    for wait in (0, 10, 45):
        time.sleep(wait)
        if not f['seconds']:
            ok, code = attempt(f['url'] + '=w2048-h2048', part, whole_photo, f)
            if ok:
                os.replace(part, out)
                return '2048px'
            continue
        ok, code = attempt(f['url'] + '=m22', part, whole_video, f)
        if ok:
            os.replace(part, out)
            return '720p'
        if code == '429':
            time.sleep(120)
    if f['seconds'] and code != '429':
        # no 720p copy on the server: take the file as it was recorded, and make the 720p copy here
        raw = out.with_name(out.stem + '.raw')
        ok, code = fetch(f['url'] + '=dv', raw)
        if ok:
            scale = "scale='if(gt(iw,ih),-2,min(720,iw))':'if(gt(iw,ih),min(720,ih),-2)'"
            subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', str(raw), '-vf', scale, '-c:v', 'libx264', '-crf', '20',
                            '-preset', 'veryfast', '-c:a', 'copy', '-f', 'mp4', str(part)])
        raw.unlink(missing_ok=True)
        try:
            if part.exists() and whole_video(part, f):
                os.replace(part, out)
                return 'made 720p'
        except Exception:
            pass
        part.unlink(missing_ok=True)
    print('FAILED', f['name'], code, flush=True)
    return None


def write_list(files, how):
    path = OUT / 'files.csv'
    old = {r['id']: r['how'] for r in csv.DictReader(path.open())} if path.exists() else {}
    with path.open('w', newline='') as fh:
        w = csv.DictWriter(fh, ['name', 'kind', 'seconds', 'taken_width', 'taken_height', 'how', 'bytes', 'id'])
        w.writeheader()
        for f in files:
            out = target(f)
            if not out.exists():
                continue
            got = how.get(f['id'])
            w.writerow(dict(name=f['name'], kind='video' if f['seconds'] else 'photo', seconds=f['seconds'] or '',
                            taken_width=f['width'], taken_height=f['height'],
                            how=got if got and got != 'kept' else old.get(f['id'], ''), bytes=out.stat().st_size, id=f['id']))


def folder_gb():
    return sum(p.stat().st_size for p in OUT.glob('*/*') if p.exists()) / 1e9


def main():
    files = listing()
    videos = [f for f in files if f['seconds']]
    print('album: %d files, %d photos, %d videos, %.0f minutes' % (
        len(files), len(files) - len(videos), len(videos), sum(f['seconds'] for f in videos) / 60), flush=True)
    if '--list' in sys.argv:
        print('\n'.join(f['name'] for f in files), file=sys.stderr)
        return 0
    for sub in ('photos', 'videos'):
        (OUT / sub).mkdir(parents=True, exist_ok=True)
    for stray in list(OUT.glob('*/*.part')) + list(OUT.glob('*/*.raw')):
        stray.unlink()
    how = {}
    for round_ in (1, 2, 3):
        missing = [f for f in files if not target(f).exists()]
        if not missing or full.is_set():
            break
        if round_ > 1:
            time.sleep(300)
            files = listing()
            missing = [f for f in files if not target(f).exists()]
        print('pass %d: %d files to get' % (round_, len(missing)), flush=True)
        done = 0
        with cf.ThreadPoolExecutor(6) as photo_pool, cf.ThreadPoolExecutor(12) as video_pool:
            jobs = {(video_pool if f['seconds'] else photo_pool).submit(get, f): f for f in missing}
            for job in cf.as_completed(jobs):
                how[jobs[job]['id']] = job.result()
                done += 1
                if done % 50 == 0:
                    write_list(files, how)
                    print('  %d of %d, %.1f GB in the folder, %.0f GB free' % (
                        done, len(missing), folder_gb(), shutil.disk_usage(OUT).free / 1e9), flush=True)
        write_list(files, how)
    missing = [f for f in files if not target(f).exists()]
    print('END: %d of %d files, %.1f GB, %d missing%s' % (
        len(files) - len(missing), len(files), folder_gb(), len(missing), ', stopped: disk nearly full' if full.is_set() else ''), flush=True)
    for f in missing:
        print('  missing', f['name'])
    return 1 if missing else 0


if __name__ == '__main__':
    sys.exit(main())
