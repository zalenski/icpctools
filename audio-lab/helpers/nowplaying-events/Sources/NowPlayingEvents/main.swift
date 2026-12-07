// Now-playing events for Spotify and Music.
//
// This is the app-specific source. It does not call MediaRemote.
// On macOS 15.4 and later that private API is entitlement-gated, and a
// process that is not an Apple bundle is refused. All-apps updates come
// from `media-control stream` (ungive/mediaremote-adapter) in the Java
// player, which falls back to this helper.
//
// Build on macOS (no Xcode project):
//
//   cd audio-lab/helpers/nowplaying-events
//   swift build -c release
//
// Or, from that directory:
//
//   swiftc -O -o NowPlayingEvents Sources/NowPlayingEvents/main.swift
//
// One JSON object per line on stdout, flushed, whenever playback changes.
// Keys are always present. A missing string or number is null.
//
//   source, state, title, artist, album, duration, elapsed,
//   timestamp, playbackRate
//
// state is "playing" or "paused". duration and elapsed are seconds.
// timestamp is unix seconds at the moment the line is written.
// playbackRate is the player's rate, or 1 while playing and 0 while paused.
//
// Distributed notifications, no entitlements:
//   com.spotify.client.PlaybackStateChanged
//   com.apple.Music.playerInfo
// Spotify's Duration and Music's Total Time are milliseconds.
// Playback Position is seconds. These notifications are not a query, so
// there is no initial line until the player changes.
//
// Stdin is not read for commands. When it closes, this process exits, so it
// dies with the Java parent that owns the pipe.

import Darwin
import Foundation

private let outputLock = NSLock()

private func emit(object: [String: Any]) {
    outputLock.lock()
    var data: Data?
    do {
        data = try JSONSerialization.data(withJSONObject: object, options: [])
    } catch {
        data = nil
    }
    if data != nil {
        if let text = String(data: data!, encoding: .utf8) {
            print(text)
            fflush(stdout)
        }
    }
    outputLock.unlock()
}

private func jsonValue(_ value: String?) -> Any {
    if value == nil {
        return NSNull()
    }
    return value!
}

private func jsonValue(_ value: Double?) -> Any {
    if value == nil {
        return NSNull()
    }
    return value!
}

private func playbackState(_ raw: String?) -> String {
    if raw == nil {
        return "paused"
    }
    if raw!.lowercased() == "playing" {
        return "playing"
    }
    return "paused"
}

private func emitTrack(
    source: String,
    state: String,
    title: String?,
    artist: String?,
    album: String?,
    duration: Double?,
    elapsed: Double?,
    rate: Double?
) {
    let playing = playbackState(state)
    var resolved = rate
    if resolved == nil {
        if playing == "playing" {
            resolved = 1.0
        } else {
            resolved = 0.0
        }
    }
    var object: [String: Any] = [:]
    object["source"] = source
    object["state"] = playing
    object["title"] = jsonValue(title)
    object["artist"] = jsonValue(artist)
    object["album"] = jsonValue(album)
    object["duration"] = jsonValue(duration)
    object["elapsed"] = jsonValue(elapsed)
    object["timestamp"] = Date().timeIntervalSince1970
    object["playbackRate"] = resolved!
    emit(object: object)
}

private func stringField(_ info: [AnyHashable: Any], _ keys: [String]) -> String? {
    for key in keys {
        let value = info[key]
        if value == nil {
            continue
        }
        if let text = value as? String {
            if !text.isEmpty {
                return text
            }
        }
    }
    return nil
}

private func numberField(_ info: [AnyHashable: Any], _ keys: [String]) -> Double? {
    for key in keys {
        let value = info[key]
        if value == nil {
            continue
        }
        if let number = value as? NSNumber {
            return number.doubleValue
        }
        if let text = value as? String {
            if let number = Double(text) {
                return number
            }
        }
    }
    return nil
}

private func emitDistributed(source: String, info: [AnyHashable: Any]) {
    let state = stringField(info, ["Player State", "state"])
    let title = stringField(info, ["Name", "Title", "title"])
    let artist = stringField(info, ["Artist", "artist"])
    let album = stringField(info, ["Album", "album"])
    var duration = numberField(info, ["Total Time", "Duration"])
    if duration != nil {
        duration = duration! / 1000.0
    }
    let elapsed = numberField(info, ["Playback Position", "Player Position", "Elapsed Time", "elapsedTime"])
    let rate = numberField(info, ["Playback Rate", "playbackRate"])
    emitTrack(
        source: source,
        state: playbackState(state),
        title: title,
        artist: artist,
        album: album,
        duration: duration,
        elapsed: elapsed,
        rate: rate
    )
}

private final class DistributedListener: NSObject {
    @objc func spotifyChanged(_ note: Notification) {
        if note.userInfo == nil {
            return
        }
        emitDistributed(source: "Spotify", info: note.userInfo!)
    }

    @objc func musicChanged(_ note: Notification) {
        if note.userInfo == nil {
            return
        }
        emitDistributed(source: "Music", info: note.userInfo!)
    }
}

private func watchStdin() {
    DispatchQueue.global(qos: .utility).async {
        while true {
            let data = FileHandle.standardInput.availableData
            if data.isEmpty {
                exit(0)
            }
        }
    }
}

private func usage() {
    fputs("usage: NowPlayingEvents\n", stderr)
    fflush(stderr)
}

if CommandLine.arguments.count != 1 {
    usage()
    exit(2)
}

setvbuf(stdout, nil, _IOLBF, 0)
watchStdin()

let listener = DistributedListener()
let center = DistributedNotificationCenter.default()
center.addObserver(
    listener,
    selector: #selector(DistributedListener.spotifyChanged(_:)),
    name: Notification.Name("com.spotify.client.PlaybackStateChanged"),
    object: nil,
    suspensionBehavior: .deliverImmediately
)
center.addObserver(
    listener,
    selector: #selector(DistributedListener.musicChanged(_:)),
    name: Notification.Name("com.apple.Music.playerInfo"),
    object: nil,
    suspensionBehavior: .deliverImmediately
)

RunLoop.main.run()
