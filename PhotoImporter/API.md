# CDS photo files API

Requires an admin or presentation-admin account. Files live directly in `present/photos`
or `present/photos-NAME`.

| Endpoint | Description |
| --- | --- |
| `GET /api/photos/catalogs` | List existing photo catalogs. |
| `GET /api/photos/catalogs/{catalog}/files` | List files in a catalog. |
| `GET /api/photos/catalogs/{catalog}/files/{filename}` | Download a file. |
| `HEAD /api/photos/catalogs/{catalog}/files/{filename}` | Get file headers and checksum. |
| `PUT /api/photos/catalogs/{catalog}/files/{filename}` | Upload a file. |
| `DELETE /api/photos/catalogs/{catalog}/files/{filename}` | Delete a file. |

- HEAD returns no file body. `Repr-Digest: sha-256=:BASE64:` contains the SHA-256
  checksum of the entire stored file, calculated on each HEAD request. Missing files
  return HTTP 404. File listings do not calculate checksums.
- PUT accepts raw image bytes and creates the catalog if needed. Identical bytes
  return `unchanged`; a new file returns `created`. Different existing bytes return
  HTTP 409 (`exists`), unless `?overwrite=true` is supplied, in which case the result
  is `replaced`.
- Uploads are limited to 100 MiB and replace files atomically. Temporary uploads stay
  outside served catalogs.

### File listings

File listings return:

```json
{
  "files": [
    {
      "name": "Team photo.jpg",
      "size": 245760,
      "modified": 1796464800000,
      "href": "/api/photos/catalogs/photos/files/Team%20photo.jpg"
    }
  ]
}
```

Each entry describes a regular file. `size` is in bytes, `modified` is the last
modification time in Unix milliseconds, and `href` is the download URL.
