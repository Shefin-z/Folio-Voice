"""Package the built APKs, project sources, reports, and checksums locally."""
from pathlib import Path
import hashlib
import shutil
import zipfile

root = Path(__file__).resolve().parents[1]
out = root / 'dist'
out.mkdir(exist_ok=True)
for module, label in [('app', 'folio-voice-phone-debug.apk'), ('wear', 'folio-voice-watch-debug.apk')]:
    shutil.copy2(root / module / 'build/outputs/apk/debug' / f'{module}-debug.apk', out / label)
for name in ['README.md', 'FEATURES.md', 'DEPENDENCIES.md', 'TESTING.md', 'SOURCE_REVIEW.md', 'FIXES_1.0.1.md']:
    shutil.copy2(root / name, out / name)
with zipfile.ZipFile(out / 'folio-voice-source.zip', 'w', zipfile.ZIP_DEFLATED) as archive:
    for file in root.rglob('*'):
        rel = file.relative_to(root)
        if any(x in {'.tools', '.gradle', '.kotlin', '.idea', 'build', 'dist', '.git', '__pycache__', 'node_modules'} for x in rel.parts):
            continue
        if file.is_file() and file.name != 'local.properties':
            archive.write(file, rel)
reports = out / 'reports'
reports.mkdir(exist_ok=True)
for name, source in [('tests', 'app/build/reports/tests/testDebugUnitTest'), ('screens', 'app/build/screens')]:
    if (root / source).exists():
        shutil.copytree(root / source, reports / name, dirs_exist_ok=True)
for report in (root / 'app/build/reports').glob('lint-results-debug.*'):
    shutil.copy2(report, reports)
shutil.copytree(root / 'docs', out / 'html-preview', dirs_exist_ok=True)
if (root / '.tools/prototype-tests').exists():
    shutil.copytree(root / '.tools/prototype-tests', reports / 'prototype', dirs_exist_ok=True)
with zipfile.ZipFile(out / 'folio-voice-html-preview.zip', 'w', zipfile.ZIP_DEFLATED) as archive:
    for file in (root / 'docs').rglob('*'):
        if file.is_file():
            archive.write(file, file.relative_to(root / 'docs'))
files = sorted(x for x in out.iterdir() if x.suffix in {'.apk', '.zip'})
(out / 'SHA256SUMS.txt').write_text('\n'.join(f'{hashlib.file_digest(f.open("rb"), "sha256").hexdigest()}  {f.name}' for f in files) + '\n')
print('\n'.join(f'{f.name}  {f.stat().st_size:,} bytes' for f in files))
