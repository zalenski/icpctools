# Photo importer web UI

Build the [CLI](README.md). Install frontend dependencies once with `pnpm install`
in `PhotoImporter/ui`, then package the optional frontend:

```sh
ant -f PhotoImporter/build.xml web
java -cp 'PhotoImporter/staging/*' org.icpc.tools.photoimporter.PhotoWebServer
```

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
