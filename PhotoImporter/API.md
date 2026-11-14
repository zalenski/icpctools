# CDS photo API

All catalog access uses HTTP, including co-hosted operation, and requires an admin
or presentation-admin account:

- `GET /api/photos/catalogs`: list catalogs.
- `GET/PUT /api/photos/catalogs/{catalog}/sources`: import definitions.
- `GET /api/photos/catalogs/{catalog}/index`: indexed metadata.
- `POST /api/photos/catalogs/{catalog}/imports/{id}/photos`: multipart `metadata`
  and display-image bytes; returns metadata with the allocated filename.
- `PUT /api/photos/catalogs/{catalog}/imports/{id}/photos`: metadata-only update;
  returns 404 if the photo/file is missing so the importer can upload it again.
- `DELETE /api/photos/catalogs/{catalog}/imports/{id}/photos?photoId=…`: remove one
  indexed photo belonging to this import.

Uploads/indexes use atomic replacement. Each completed upload is available
immediately. CDS preserves manually placed files and other imports.

## Image records

Each catalog has a `photos-index.json` containing a `photos` array. Each record has
`importId`, `photoId`, `file`, `width`, `height` and `fetchTime`, with an optional
string-to-string JSON object `metadata`. For example:

```json
{
  "importId": "teams",
  "photoId": "123",
  "file": "photo-123.jpg",
  "width": 1920,
  "height": 1080,
  "fetchTime": 1700000000000,
  "metadata": { "title": "Team photo", "owner": "Photographer" }
}
```

Dimensions describe the uploaded display image and are supplied by the client;
CDS neither decodes nor resizes images. Zero denotes an unknown dimension.
`fetchTime` is a client-supplied timestamp in milliseconds since the Unix epoch,
recording when the published image was fetched or prepared; zero means unknown.
It is not the time of the last import pass or CDS receipt.

`metadata` contains client-owned string values. CDS does not interpret source
URLs, captions or licenses. Send values as JSON strings; nested objects, arrays,
booleans and null values are not supported. Omit unavailable fields. Original
filenames belong in the importer's local state. The importer includes its size
limits as a comparison string in metadata (`maxSize`, for example `800x600`,
`800x`, `x600` or `x` for no limits).

An upload returns the stored record, including the actual `file` allocated by
CDS if the requested name was already occupied. Later updates preserve that name.
Deletion requires the indexed `importId` and `photoId`; unindexed files are left
alone. Metadata-only PUT replaces the metadata, timestamp and declared dimensions, preserves
the existing filename and never changes image bytes. The importer decides whether
an image upload is needed.

Uploads allow up to 100 MiB per multipart file and 101 MiB per request. JSON parts
and bodies are limited to 64 KiB.

See [the CLI guide](README.md) for setup and import commands.
