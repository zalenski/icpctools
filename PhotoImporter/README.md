# Photo importer

Upload images from a local directory or Flickr album to a CDS photo catalog.
Download and extract the Photo Importer release ZIP. Pass connection and source
options on the command line:

```sh
./photoImporter.sh \
  --cds https://localhost:8443 --user admin --password PASSWORD \
  --source /absolute/path/to/photos --catalog teams --max-width 1920
```

On Windows, use `photoImporter.bat` with the same arguments.

A directory imports its immediate regular files; subdirectories are not scanned.
A single file or `file:` URI also works. Unsupported files are skipped. Images
are decoded and optionally scaled down on the importer, then uploaded one at a
time. Temporary originals and display files are removed after the attempt.

Catalog `teams` means `present/photos-teams`; the default is `present/photos`.
Choose `catalog:teams` in the Photos presentation. Local filenames are preserved.

- Before uploading, the importer compares the prepared image with the CDS HEAD
  checksum. Identical bytes are reported as `unchanged` without uploading them.
- Different bytes with an existing filename are skipped (`exists`). Use
  `--overwrite` to replace them atomically.
- `--dry-run` prepares images and reports actions without changing CDS.
- `--delete-other` lists destination files not in the successful import and asks
  for confirmation. Use `--force` to confirm without a terminal. It affects all
  other files in that catalog, regardless of how they arrived. Errors or an
  interrupted import prevent deletion. With `--dry-run` it only lists candidates.
- `--insecure-cds` permits a local self-signed CDS certificate. Source TLS
  verification is unchanged.

The optional [web UI](WEB-UI.md) saves its own settings and offers a run-once button.

See [API.md](API.md) for the HTTP API reference.

## Flickr

```sh
./photoImporter.sh \
  --cds https://cds.example --user photos --password PASSWORD \
  --source flickr://album/123456789 --flickr-key KEY --max-width 1920
```

A normal Flickr album URL also works. `--tag 'event$Team Photos'` filters Flickr's
normalized tags. Originals (or the largest exposed images) are fetched on each
run and discarded after processing. Stable `flickr-ID.ext` filenames make repeated
imports use the same overwrite rules. Albums over 40 pages are rejected before
uploading anything.

## Building

Requires Java 17+:

```sh
ant -f ContestModel/build.xml jar
ant -f PhotoImporter/build.xml
```

The release ZIP and its checksums are written to `dist/`. The archive contains the
start scripts, usage guides and JAR files in `lib/`. The repository's `ant build`
also builds this utility.

For a JAR-only build, use `ant -f PhotoImporter/build.xml jar`. From a source
checkout, run it with:

```sh
java -cp 'PhotoImporter/staging/*' org.icpc.tools.photoimporter.PhotoImporter --help
```
