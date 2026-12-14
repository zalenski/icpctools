from pathlib import Path
import os
import subprocess
import tempfile

repo = Path(__file__).resolve().parents[3]
work_root = repo / 'slask/codex/photo-ui-playwright'
work_root.mkdir(parents=True, exist_ok=True)
work = Path(tempfile.mkdtemp(prefix='run-', dir=work_root))
classes = work / 'classes'
classes.mkdir()
classpath = os.pathsep.join(str(repo / path) for path in (
    'PhotoImporter/staging/*', 'CDS/bin', 'ContestModel/bin', 'CDS/*', 'ContestModel/lib/*'))
subprocess.run([
    'javac', '--release', '17', '-cp', classpath, '-d', str(classes),
    str(repo / 'CDS/test/org/icpc/tools/cds/photos/PhotoApiTestServer.java'),
    str(Path(__file__).with_name('PhotoWebFixture.java')),
], check=True)
os.chdir(repo)
os.execvp('java', [
    'java', '-Djava.awt.headless=true', '-Djava.io.tmpdir=' + str(work),
    '-cp', str(classes) + os.pathsep + classpath,
    'org.icpc.tools.cds.photos.PhotoWebFixture', str(work),
])
