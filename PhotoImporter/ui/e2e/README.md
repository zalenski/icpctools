# Browser tests

The Chromium suite runs the built web UI against a local Java importer and the
CDS photo servlet. All photos and credentials are test fixtures; Flickr is not used.
It covers destination thumbnails, keyboard browsing in the large preview, deletion
previews and confirmation, repeated imports, and a narrow viewport.

Install frontend dependencies with `pnpm install` in `PhotoImporter/ui`, then build
the servers and frontend from the repository root:

```sh
ant -f ContestModel/build.xml jar
ant -f CDS/build.xml build
ant -f PhotoImporter/build.xml web
```

In `PhotoImporter/ui`:

```sh
pnpm exec playwright install chromium --only-shell
pnpm test:e2e
```

On Linux, add `--with-deps` when installing Chromium to install system libraries.
Playwright starts and stops the fixture server on port 8788. Temporary fixture
directories, reports, screenshots and failure traces are kept under
`slask/codex/photo-ui-playwright/`. CI installs Chromium and runs the same suite.
