# Photo importer web UI

Extract the Photo Importer release ZIP and start the web launcher:

```sh
./photoImporterUI.sh
```

On Windows, use `photoImporterUI.bat`. The frontend is bundled in
`lib/photoImporter.jar`; running it requires Java.

Open <http://127.0.0.1:8787/photo-importer/>. Set the CDS connection, local folder
or Flickr album, catalog and optional size limits. “Run once” uses the same code
as the CLI. Existing different files are skipped unless “Overwrite” is checked.
“List files on CDS” shows the current destination contents with thumbnails. Click
a photo to open a large preview, use the left/right arrow keys to browse, and
Escape or click the image to close. The preview has no controls over the image.

After an import without errors, the UI lists destination files not in that
import, also with thumbnails and large previews. Review the list and press “Delete these files” to confirm. Nothing is
automatically deleted. Changing or saving settings invalidates that confirmation.

Settings, including credentials, are saved privately on the importer in
`photo-importer.properties`. Secret fields are left blank in browser responses;
leave a field blank to keep its saved value. The CLI takes its settings from
command-line options.

Launcher arguments: `--config FILE`, `--port PORT`, `--ui DIRECTORY` (development
frontend assets). The server binds to localhost and checks host/origin and a
per-launch token for mutations. In development, run `pnpm dev` in `ui`; the Vite
proxy targets this launcher (`IMPORTER_URL` overrides the target).

## Testing

In `PhotoImporter/ui`, `pnpm check` checks types and `pnpm test` runs frontend
unit tests. See [Browser tests](ui/e2e/README.md) for the Chromium integration suite,
which also runs in CI.

## Building

Install frontend dependencies with `pnpm install` in `PhotoImporter/ui`, then build
from the repository root:

```sh
ant -f ContestModel/build.xml jar
ant -f PhotoImporter/build.xml
```

The release ZIP includes both the CLI and web UI launchers. `ant -f
PhotoImporter/build.xml web` bundles the UI in the JAR without creating a release
ZIP. From a source checkout, start it with:

```sh
java -cp 'PhotoImporter/staging/*' org.icpc.tools.photoimporter.PhotoWebServer
```
