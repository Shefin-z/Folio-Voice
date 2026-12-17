"""Publish this user's reviewed project using Git Credential Manager, without persisting tokens.

Usage: python scripts/publish_github.py
The owner has authorized publication to Shefin-z/Folio-Voice.
"""
import http.client
import hashlib
import json
import os
import ssl
from pathlib import Path
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
OWNER, NAME, TAG = 'Shefin-z', 'Folio-Voice', 'v1.0.6'
REPO = f'{OWNER}/{NAME}'

def credentials():
    reply = subprocess.run(['git', 'credential', 'fill'], input=f'protocol=https\nhost=github.com\nusername={OWNER}\n\n',
                           text=True, capture_output=True, check=True,
                           env={**os.environ, 'GIT_TERMINAL_PROMPT': '0', 'GCM_INTERACTIVE': 'never'})
    values = dict(line.split('=', 1) for line in reply.stdout.splitlines() if '=' in line)
    return values['password']

def main():
    # Use the operating system trust store on Windows, including its managed CAs.
    if os.name == 'nt':
        try:
            import truststore
        except ImportError:
            from pip._vendor import truststore
        context = truststore.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    else:
        context = ssl.create_default_context()
    token = credentials()
    headers = {'Authorization': f'Bearer {token}', 'User-Agent': 'Folio-Voice-release',
               'Accept': 'application/vnd.github+json', 'X-GitHub-Api-Version': '2022-11-28'}
    def api(method, endpoint, body=None):
        data = None if body is None else json.dumps(body).encode()
        request = urllib.request.Request('https://api.github.com'+endpoint, data=data, method=method,
                                         headers={**headers, 'Content-Type': 'application/json'})
        with urllib.request.urlopen(request, timeout=90, context=context) as response:
            raw = response.read()
            return json.loads(raw) if raw else None
    user = api('GET', '/user')
    assert user['login'].lower() == OWNER.lower(), 'Saved account does not match the requested owner'
    try:
        repo = api('GET', '/repos/'+REPO)
    except urllib.error.HTTPError as error:
        if error.code != 404:
            raise
        repo = api('POST', '/user/repos', {'name': NAME, 'private': False,
                    'description': 'Native offline Android ebook and TTS reader, with an interactive HTML preview.',
                    'homepage': f'https://{OWNER}.github.io/{NAME}/', 'auto_init': False})
    assert repo['owner']['login'].lower() == OWNER.lower()
    # Never overwrite an existing remote branch or unrelated local history.
    def git(*args):
        return subprocess.run(['git', *args], cwd=ROOT, check=True, text=True, capture_output=True)
    if not (ROOT/'.git').exists():
        git('init', '-b', 'main')
    existing = git('remote').stdout.split()
    if 'origin' not in existing:
        git('remote', 'add', 'origin', f'https://github.com/{REPO}.git')
    assert git('remote', 'get-url', 'origin').stdout.strip() == f'https://github.com/{REPO}.git'
    git('add', '.')
    if git('diff', '--cached', '--name-only').stdout.strip():
        git('commit', '-m', 'Build Folio Voice Android reader and tested interactive HTML preview')
    git('push', '-u', 'origin', 'main')
    print('Repository', repo['html_url'], flush=True)
    try:
        pages = api('POST', f'/repos/{REPO}/pages', {'source': {'branch': 'main', 'path': '/docs'}})
    except urllib.error.HTTPError as error:
        if error.code not in (409, 422):
            raise
        pages = api('GET', f'/repos/{REPO}/pages')
    print('Preview', pages['html_url'], flush=True)
    body = (ROOT/'RELEASE_NOTES.md').read_text(encoding='utf-8')
    try:
        release = api('GET', f'/repos/{REPO}/releases/tags/{TAG}')
    except urllib.error.HTTPError as error:
        if error.code != 404:
            raise
        release = next((r for r in api('GET', f'/repos/{REPO}/releases') if r['tag_name']==TAG),None)
        if release is None:
            release = api('POST', f'/repos/{REPO}/releases', {'tag_name': TAG, 'target_commitish': 'main',
                          'name': 'Folio Voice 1.0.6 · Background listening and smaller downloads', 'body': body, 'draft': '--draft' in sys.argv, 'prerelease': False})
    existing_assets = {a['name']: a for a in release['assets']}
    for filename in ['folio-voice-phone-arm64.apk', 'folio-voice-phone-universal.apk', 'folio-voice-watch.apk', 'folio-voice-html-preview.zip',
                     'folio-voice-source.zip', 'SHA256SUMS.txt']:
        file = ROOT/'dist'/filename
        if filename in existing_assets:
            digest='sha256:'+hashlib.file_digest(file.open('rb'),'sha256').hexdigest()
            if existing_assets[filename].get('digest') == digest:
                continue
            # Refresh documentation/source bundles during this preview publication.
            # APKs already distributed are immutable here and require a new release.
            assert file.suffix in {'.zip','.txt'}, 'Existing APK differs. Create a new release.'
            api('DELETE', f'/repos/{REPO}/releases/assets/{existing_assets[filename]["id"]}')
        url = urllib.parse.urlsplit(release['upload_url'].split('{')[0])
        connection = http.client.HTTPSConnection(url.netloc, timeout=240, context=context)
        try:
            connection.putrequest('POST', url.path+'?'+urllib.parse.urlencode({'name': filename}))
            for key, value in {**headers, 'Content-Type': 'application/octet-stream',
                               'Content-Length': str(file.stat().st_size)}.items():
                connection.putheader(key, value)
            connection.endheaders()
            with file.open('rb') as data:
                while chunk := data.read(1024*1024):
                    connection.send(chunk)
            response = connection.getresponse()
            result = json.loads(response.read())
            assert response.status == 201, f'Upload failed for {filename}: HTTP {response.status}'
            print('Uploaded', result['name'], result['size'], flush=True)
        finally:
            connection.close()
    print('Release', release['html_url'], flush=True)

if __name__ == '__main__':
    main()
