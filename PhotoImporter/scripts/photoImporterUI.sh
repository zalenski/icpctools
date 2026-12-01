#!/usr/bin/env bash

libdir="$(dirname "$0")/lib"
exec java -cp "$libdir/*" org.icpc.tools.photoimporter.PhotoWebServer "$@"
