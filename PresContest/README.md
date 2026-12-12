# The ICPC Presentation Client  

![](docs/presentationIcon.png){width=50}

An ICPC Tool

## Introduction
The ICPC Presentation System provides a mechanism for generating "slide show" presentations containing
user-provided images, photos, and a variety of live data from a running contest.
The Presentation System consists of two components: _Presentation Clients_ and the _Presentation Admin_.
This document describes the Presentation Client component;
refer to the separate documentation on the Presentation Admin for an explanation of how that component operates.

A Presentation Client is a single process which displays (rotates between) one or more _presentations_.
The Presentation System contains a wide variety of built-in presentations, each of which is identified 
by having both a _number_ and a _title_ (also referred to as its _name_).
Each presentation client is started by giving it a list of the
presentations (by number or title) that the client should display. It is allowable to start multiple
simultaneous presentation clients, each displaying its own (possibly overlapping) set of presentations.
Each separate presentation client is typically run on a separate machine, with each machine connected 
to a projector or large display to allow many people to watch. (At the ICPC World Finals, for example,
as many as 10 or more separate screens are displayed, each running its own specified sequence of presentations.)

Some built-in presentations incorporate data from a running contest. For example, one presentation
knows how to display the current contest scoreboard, updating it as the contest progresses;
another displays a rising (animated) balloon, labeled with the appropriate team and problem letter/color,
whenever a team solves a problem; 
another presentation shows a graph of the languages used to solve problems so far in the contest; 
another shows the runs currently in the "judge's queue" and the judgment each runs receives
as it exits the queue;
still another presentation shows the current contest clock (remaining time); 
and so forth.

The following images show some of the many built-in presentations which can be displayed by the
Presentation System; see below for a complete list of available presentations.

![Presentation Samples](docs/PresentationCollage.png)

## Input Data Sources

When a Presentation Client is started it must be told, in addition to what presentations to display,
where to obtain its input data (images, contest events, etc.).
This is referred to as specifying a _contest source_.
Presentation Clients can obtain their input data from two different types of contest sources:
a compliant [_Contest API_](https://ccs-specs.icpc.io/2026-01/contest_api), or a
a [_Contest Package_](https://ccs-specs.icpc.io/2026-01/contest_package) folder.

When connecting to a live contest via the Contest API, the Presentation Client works
by reading the _event feed_.
The ICPC Presentation System will work with any CCS or the CDS that produces an event feed which is 
compliant with the Contest API specification.
Tools known to produce compliant event feeds include
[Contest Data Server](https://tools.icpc.global/cds/), 
[DOMjudge](https://www.domjudge.org),
[PC-Squared](https://pc2ccs.github.io/), and 
[Kattis](https://www.kattis.com); 
other Contest Control Systems may also produce compatible event feeds and 
hence work with the Presentation System.

A second way to provide the Presentation Client with input data is by creating a _Contest Package_ folder
as per the reference above.

## Using the Presentation Client

### Installation

To install the Presentation Client, download and unzip the Presentation Client 
distribution package to any convenient location. 
The Presentation Client itself is a collection of Java programs (components).
The distribution is a self-contained package which contains 
all the Java libraries and other components necessary to run the Presentation Client.
(Note however that Java version 17 or higher must be installed on the machine.)

### Operation

The Presentation Client is designed to run in one of two modes: _standalone_ 
or _admin_controlled_. This document focuses on using the Presentation Client
in _standalone_ mode. Using the Presentation Client in _admin-controlled_ mode
requires installing the separate _Presentation Admin_ ICPC Tool; that usage
is discussed briefly below and is described in greater detail in the separate 
documentation for the Presentation Admin (a separate ICPC Tool).

#### Standalone Mode

The Presentation Client distribution includes a set of scripts which can be used to launch the program,
standalone.bat for Windows platforms and standalone.sh for macOS and Linux.
(for Linux or similar systems see _Additional Notes_, below)
Also, see the Presentation Admin documentation for information regarding a
second script, _client.bat_, which is contained in the Presentation Client
distribution.

The _standalone_ script assumes it is being run from the main 
Presentation Client folder (i.e. from the folder where the distribution was unzipped)
and is invoked with a set of command line parameters to control its operation.

The first parameter to the script specifies a contest data source, either a URL to a
Contest API server, or a local folder that is the root of a _Contest Package_
as described above.

If the first parameter is a URL, the Presentation Client expects the next two parameters to
specify a user name and password. This user name and password are used to login to 
the Contest API.

The final parameter must be a "--p" option followed by a set of presentation names or numbers, 
separated by spaces; for example, "2 4 clock" (which requests a presentation sequence
consisting of presentation number 2, then number 4, then the presentation named "clock").
 
To terminate a running presentation, press Ctrl-Q. To see debug information including the
the current presentation and frame rate, use Ctrl-D.

#### Admin-Control Mode

As described above, the Presentation Client provides support for displaying
(rotating between) one or more individual presentations. Each instance of the Presentation
Client is limited to this functionality; multiple instances can be started but
they have no knowledge of each other, there is no way to coordinate their
content other than manually when they are started, and there is no way to change
the content of a given Presentation Client except by shutting it down and restarting it.

The ICPC Tool set also includes a separate tool called the _Presentation Admin_
(see the [ICPCTools website](https://tools.icpc.global)). 
The Presentation Admin tool provides functionality
for managing multiple Presentation Clients; it allows dynamically changing the content
of each of many clients along with additional related functions.

If a Presentation Client is going to be used in conjunction with a Presentation Admin,
the Presentation Client must be started in a slightly different way. This is supported
by a second script (batch file) named _client.bat_.

Like the _standalone_ script, the _client_ script assumes it is being run from the main 
Presentation Client folder (i.e. from the folder where the Presentation *Client*
distribution was unzipped)
and is invoked with a set of command line parameters to control its operation.
In this case, however, the parameters are used to register with
a Contest Data Server (CDS) and await further instructions from an Admin.

Similar to the _standalone_ script, the first three parameters to the _client_ script
must be a URL to a CDS, a user name, and a password. You do not
use "--p" since the list of presentations to display will be configured using an Admin.

If you are running multiple presentation clients it is useful to be able to
differentiate them. The "--name" option can be used followed by a string
(e.g. "--name left-screen") to uniquely identify this particular client in
the Admin.


## Usage

The general form for executing the Presentation Client in standalone mode is

```
  standalone.bat/sh contestURL user password [options], or
  standalone.bat/sh contestPath [options]
```
where
```
  contestURL is an HTTPS URL to connect to a CDS, followed by user and password

  contestPath is a local folder to load from a contest package
```

The general form for executing the Presentation Client in admin-controlled mode is

```
  client.bat/sh CDSurl user password [options]
```
where
```
  CDSurl is an HTTPS CDS URL, followed by user and password
  
```

#### Command Line Options

```
--p <presentations>
```
Standalone client only. Any number of parameters specifying the presentation(s) to display.
Each parameter must by a number or partial presentation name. For example, "2 4 clock" which
requests a presentation sequence consisting of presentation number 2, then number 4, then
the presentation named "clock". Run without any options to see the list of available
presentations.

```
--name <name>
```
Admin-controlled client only. Specifies a name to refer to this client in the admin, e.g.
"Stage right" or "Hallway".

```
--display <num>
```
Specifies which desktop display to use in full-screen exclusive mode. The primary display
is number 1, secondary is number 2, etc.  If this option is not specified
the default is the primary display.

```
--multiDisplay <p@wxh>
```
Specifies that this client is part of a presentation stretched across multiple client
displays. The format of the parameter is "position @ width x height", where width and
height are the number of displays horizontally and vertically, and position starts at
1 in the top left and is incremented horizontally. For example, use \"2@3x2\" to
indicate this client is position 2 (top middle) in a 3x2 grid.

```
--light
```
Light mode - use a white background and shift colors to match.

```
--display_name <template>
```
Allows you to change the way team names are displayed using a template with the following
parameters:

| Parameter | Value
| --- | --- |
| {team.display_name} | The team's display name, e.g. "drop tables".<br>If there is no display name the team name will be used.
| {team.name} | The team's name, e.g. "drop tables".
| {org.name} | The organizations name, often a short form, e.g. "UBC".
| {org.formal_name} | The full organization name, e.g. "University of Toronto".<br>If there is no formal name the organization name will be used.

Examples:
 - -—display_name "{team.name} ({org.name})"
 - -—display_name "{org.formal_name}"
 - -—display_name "{org.formal_name} ({team.name})"

```
--account <type>
```
Filter contest data based on what should be visible to an account of the given type. This is useful when
the Contest Control System only has a single event feed or account that includes internal information
(e.g. judgements during the freeze) and you want to show presentations in an area where it will be visible
to teams (`--account team`) or spectators (`--account spectator`).


## Examples

```
  standalone.bat https://cds user pwd --p logo pictures
```

The above command starts the Presentation Client, causes it to connect to a CDS at the specified
URL using the specified user name ("user") and password ("pwd"), and begins alternating between
two presentation displays: the first consisting of the ICPC Contest Logo, the second
consisting of a set of pictures obtained from the appropriate CDS URL.
  
```
  standalone.bat c:\myContest --p 1 3 16
```

The above command starts the Presentation Client, causes it to load contest information
from the Contest Package whose root is the folder "c:\\myContest", and begins
alternating between presentations 1, 3, and 16.

```
  client.sh https://cds user pwd --name "Site 2"
```

The above command starts a Presentation Client in admin-controlled mode, causing it
to connect to the CDS specified by the URL _https://cds_ logging in 
with the name "user" and the password "pwd" and registering itself with the Presentation
Admin as "Site 2". The Presentation Client then remains
quiescent with a blank screen until it receives a command from a Presentation Admin
(forwarded via the CDS) telling it what to display.

## Available Presentations

The Presentation System contains a variety of built-in presentations which can be
displayed by Presentation Clients.
(It is also possible for users to create their own presentations, both static
and dynamic, and to include them into the ICPC Presentation System; a future version 
of this document will provide information on how that works.)
Some of the available presentations are listed in the table below, which shows
their identifying number and name, the internal specification by which they are known,
and notes on their operation. (Note that the numbers will be different, and some
presentations are only useful when used in conjunction with the Presentation Admin.)

Available presentations:

|   # | Name                        | Id                        | Description
| --: | ----                        | ----                      | ----
|    | **Beta**
|  1 | Better Fireworks            | .better.fireworks         | 
|  2 | Contest Floor               | .floor                    | Shows the contest floor and all the teams competing
|  3 | Floor Activity              | .old.floor                | Displays the contest floor
|    | **Chart**
|  4 | Historical comparison       | .chart.historical         | 
|  5 | Judge Queue Depth           | .chart.queue.depth        | 
|  6 | Judgement time              | .chart.judgement.time     | 
|  7 | Languages                   | .chart.language           | 
|  8 | Problem comparison          | .chart.problem.comparison | 
|  9 | Problem detail              | .chart.problem.detail     | 
| 10 | Problem summary             | .chart.problem.summary    | Shows attempts, solutions, and fastest solution time for each problem.
| 11 | Scoreboard                  | .chart.score              | Shows position of contest leaders through the contest.
| 12 | Total Problems              | .chart.total.problems     | 
|    | **Clock**
| 13 | Contest clock               | .clock                    | The contest time remaining.
| 14 | Countdown                   | .countdown                | A countdown clock for start and end of a contest.
| 15 | Countdown with sites status | .multisitecountdown       | A countdown clock for start of a contest that includes status of every site.
| 16 | Polar countdown             | .polar                    | A polar countdown clock for start and end of a contest.
|    | **Fun**
| 17 | Bill Poucher                | .bill                     | The venerable ICPC Executive Director.
| 18 | Do not touch anything       | .doNotTouch               | A pre-contest message from the ICPC World Finals Systems Director.
| 19 | Fireworks                   | .fireworks                | 
| 20 | Mohamed Fouad               | .mohamed                  | 
|    | **ICPC**
| 21 | Balloon Path                | .balloon.path             | Contest floor showing moving submissions and balloons
| 22 | Commentary                  | .commentary               | Displays contest commentary.
| 23 | Fading Logos                | .org.logo.fade            | Shows the logos of all organizations by fading between them
| 24 | Logo Wall                   | .org.logo.wall            | Shows all organization logos
| 25 | Person                      | .person                   | Highlight a person
| 26 | Photo and caption           | .single.photo             | The photo at CDP/present/photo.jpg and an optional message.
| 27 | Photos                      | .photos                   | A rotating set of photos in CDP/present/photos/. Property catalog:name uses CDP/present/photos-name/.
| 28 | Problem Colours             | .problems.colors          | The problem colors
| 29 | Problem summary             | .problem.summary          | 
| 30 | Single Team                 | .team                     | A team photo and name.
| 31 | Sliding Logos               | .org.logo.slide           | Slides the logos of all organizations
| 32 | Team Detail                 | .team.detail              | Highlight a team. Shows the team logo and name.
|    | **Logos and Messages**
| 33 | CCS                         | .ccs                      | The primary (and optional shadow) CCS images found in CDP/present/ccs/primary.png and shadow.png.
| 34 | ICPC Tools                  | .icpc.tools               | The ICPC Tools logo
| 35 | Image progression           | .imagebuild               | Fades through a set of images in progression (CDP/present/path*).
| 36 | Logo                        | .icpc.logo                | The contest logo.
| 37 | Logo A                      | .logo                     | Displays the contest logo (CDP/present/logoA*.png).
| 38 | Logo B                      | .logo2                    | Displays the contest logo (CDP/present/logoB*.png).
| 39 | Message                     | .message                  | A message and contest banner.
| 40 | Promotions                  | .promo                    | A rotating set of promotional images found in CDP/present/promo/.
|    | **Maps**
| 41 | Group                       | .map.group                | Shows where groups are from on a map.
| 42 | Submissions                 | .map.balloon              | A world map with team submissions coming from their location
| 43 | Team Intro                  | .map.team                 | Steps through all teams on a map.
| 44 | World                       | .map.world                | Map of the world.
|    | **Resolver**
| 45 | Award Detail                | .resolver.team.award      | 
| 46 | Judge Queue                 | .resolver.judge           | 
| 47 | List Award                  | .resolver.team.list       | 
| 48 | List Photo Award            | .resolver.team.list.photo | 
| 49 | Orgs Remaining              | .resolver.orgs            | 
| 50 | Splash                      | .resolver.splash          | 
| 51 | Team Logo                   | .resolver.team.logo       | 
|    | **Scoreboard**
| 52 | All Groups leaderboard      | .leaderboard.group.all    | 
| 53 | First solution              | .first.solution           | Tracks the first solution in the contest.
| 54 | First to solve              | .first.to.solve           | Shows which team was the first to solve each problem.
| 55 | Group leaderboard           | .leaderboard.group        | 
| 56 | Judge queue                 | .judge                    | The judgement queue. Shows all incoming submissions and the judgement.
| 57 | Leaderboard                 | .leaderboard              | 
| 58 | Scoreboard                  | .scoreboard               | The current contest standings.
| 59 | Team Judgements             | .judge.team               | A team judgement queue. Shows all incoming submissions and the judgement.
| 60 | Timeline                    | .scoreboard.timeline      | 
|    | **Team**
| 61 | Desktop                     | .icpc.team                | Team machine desktop display. Shows the team logo and name.
| 62 | Snake                       | .icpc.team.snake          | Wave based on team labels
| 63 | Sync                        | .icpc.sync                | Flashing ICPC in sync.
| 64 | Video test                  | .icpc.team.video          | A tool to verify video.
| 65 | Photobooth                  | .icpc.team.photobooth     | Webcam preview, countdown, then a photo or clip saved on the team machine and uploaded to the CDS.
| 66 | Wave                        | .icpc.team.wave           | Do the wave!
|    | **Test**
| 67 | Alignment                   | .test.align               | A grid to help with projector alignment.
| 68 | BSoD                        | .test.bsod                | A special hello from the other Bill
| 69 | Chart                       | .test.chart               | A test chart
| 70 | Clock                       | .test.clock               | The current system time on the presentation machine.
| 71 | FPS                         | .test.fps                 | A frame rate guage
| 72 | Synchronization             | .test.sync                | A moving ball to test synchronization of the system clock.
|    | **Tile Scoreboards**
| 73 | Team scoreboard             | .tile.team                | Team picture with overlayed scoreboard tile
| 74 | Tile list                   | .tile.scoreboard.list     | A contest scoreboard listed alphabetically by team
| 75 | Tile rank                   | .tile.scoreboard.rank     | A ranked contest scoreboard
| 76 | Tiles                       | .tile.scoreboard          | The current contest standings.

### Photos catalogs

Photos uses `CDP/present/photos/` when no catalog property is set. Apply a property in Presentation Admin, including while the presentation is already showing:

- `catalog:awards` reads `CDP/present/photos-awards/`
- `catalog:` or `catalog` returns to `CDP/present/photos/`
- A catalog name is 1-32 characters: a letter or digit, then letters, digits, `_`, or `-`. Other names are ignored.
- `h` and `l` still select bicubic and nearest-neighbor interpolation and can be combined with a catalog by applying them separately.
- `duration:12000` and `fade:1000` control timing independently of the catalog. Fade is off by default.
- Switching catalogs clears both fading photos and the cache; the new catalog starts without fading from the old one.

### Photobooth

Photobooth opens the team camera as soon as the presentation opens, draws a preview, and publishes an H.264 HTTP MPEG-TS stream on port 8554, the same kind of stream the CDS already pulls. This iteration does not mux audio. It holds `photobooth.camera.lock` in the client working directory (`user.dir`) with `flock` (a plain file lock on Windows) until the presentation closes. The file is created if it is missing. Ansible should flock that same path, for example `./photobooth.camera.lock` when the client is started in that directory. The client scripts pass `--enable-native-access=ALL-UNNAMED` so Java 25 allows that call.

Send one property at a time from Presentation Admin:

- `photo` or `clip` starts the 10 second countdown immediately. `photo:1733170000000` or `photo:2026-12-02T22:00:00Z` is T-0, the shutter, so the countdown starts ten seconds earlier. `clip:` uses the same forms. If less than a full 10 second countdown remains before that shutter, including a time that has already passed, the capture is not skipped and the countdown is not shortened: a full 10 second countdown runs from now. A clip starts recording 3 seconds before zero and stops 10 seconds after zero, so the file contains the lead-in. The file is its own x264 H.264 encode, separate from the HTTP stream, so a new recording can begin on a keyframe instead of waiting for one in the source. With no timestamp the countdown is 10 seconds and recording starts 7 seconds in. When the full countdown fits, the file name uses the property's T-0. When it does not, or no time was sent, the name uses the time the picture was actually taken. The same rule names a clip. The countdown is drawn on the preview and is not in the file. Photos are unchanged. One capture at a time.
- `preview:off` leaves the screen black until a countdown starts. `preview:on` shows the camera again.
- `source:` overrides the capture MRL. The default is `v4l2:///dev/video0`.
- `dir:/path` changes where photos (`.jpg`) and clips (`.ts`) are saved. The default is `~/icpc-photobooth`. The client log records each saved path.
- `upload_delay:5000` waits that many milliseconds before the first attempt to upload a new file. With no property, or `upload_delay:0`, the upload starts as soon as the file is saved. Uploading runs on its own thread and does not pause the preview, the countdown, or the next capture.
- `session` or `session:anything` restarts the sequence number. The CDS sends this when an admin changes the active session, so a new session can start while this presentation keeps running. The client does not choose the session and does not put it in the filename.

The filename is the only metadata. It is `<UTC basic ISO with milliseconds>_<local HHmmss.SSS>_<sequence, 3 digits>_<client id>.<ext>`, for example `20261202T215245.370Z_225245.370_007_client12.jpg`. UTC comes first, so a directory listing sorts by time. The sequence starts at 001 when the client switches to the presentation and whenever a `session` property arrives. The client id is the name the CDS knows: `--name`, the team id when `--name team`, or the machine address when `--name` is omitted. Characters other than letters, digits, `.`, `_`, and `-` are replaced.

A failed upload is retried after 10 seconds. The client walks the remaining failed uploads one at a time, and a new capture joins that queue. The client authenticates with the same CDS user and password it used to connect. That account must be type `presUser`, `presAdmin`, or `admin`. The sample `presentation` user is type `public` and cannot upload; the sample `photobooth` user can.

### Photobooth files on the CDS

Uploads are stored in `photobooth/<session>/` next to `present/` in the CDS config folder. Set another folder with the `photobooth` attribute on the `cds` element of `cdsConfig.xml`. A path inside `present/` is ignored. Each upload is written to a temporary file in the session directory and moved into place. Uploads are not limited to one at a time.

Until an admin sets a session, the name is `default`. A file is stored in whatever session is active when the CDS accepts the upload. The CDS remembers the session and the rate in `photobooth/.settings` and restores them after a restart.

One shared target rate, in bytes per second, applies to every upload. It is unlimited until an admin sets it. `0` or `unlimited` means no limit.

Listing, download, and the session and rate calls require admin or presAdmin. There is no public download. Use `https`, and `-k` with the sample certificate. The sample admin is `admin` / `adm1n`.

```
curl -k -u admin:adm1n https://localhost:8443/photobooth/session
curl -k -u admin:adm1n -X PUT --data-binary ceremony https://localhost:8443/photobooth/session
curl -k -u admin:adm1n https://localhost:8443/photobooth/rate
curl -k -u admin:adm1n -X PUT --data-binary 2000000 https://localhost:8443/photobooth/rate
curl -k -u admin:adm1n -X PUT --data-binary 0 https://localhost:8443/photobooth/rate
curl -k -u admin:adm1n https://localhost:8443/photobooth/
curl -k -u admin:adm1n https://localhost:8443/photobooth/ceremony
curl -k -u admin:adm1n -o photo.jpg https://localhost:8443/photobooth/ceremony/20261202T215245.370Z_225245.370_007_client12.jpg
```

`GET /photobooth/` lists sessions. `GET /photobooth/<session>` lists the files in that session. `GET /photobooth/<session>/<file>` downloads one. `PUT /photobooth/<filename>` uploads into the active session. `session` and `rate` are not session names. The same controls accept the value in the path: `PUT /photobooth/session/ceremony` and `PUT /photobooth/rate/2000000`. Setting the session also sends `session:<name>` to the running presentation clients.

A presentation user can upload the same way the client does:

```
curl -k -u photobooth:photob00th -X PUT --data-binary @photo.jpg \
  https://localhost:8443/photobooth/20261202T215245.370Z_225245.370_007_client12.jpg
```

There is no webcam in CI. Point `source:` at an ffmpeg test pattern. A live UDP stream that vlcj can open:

```
ffmpeg -re -f lavfi -i "testsrc2=size=1280x720:rate=30,drawtext=fontfile=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf:text='%{localtime\:%T}':fontsize=64:fontcolor=white:x=40:y=40" -c:v libx264 -pix_fmt yuv420p -tune zerolatency -f mpegts udp://127.0.0.1:5000
```

Then send `source:udp://@127.0.0.1:5000`. With a v4l2loopback device instead:

```
sudo modprobe v4l2loopback devices=1 video_nr=2 card_label=PhotoboothTest exclusive_caps=1
ffmpeg -f lavfi -i "testsrc2=size=1280x720:rate=30,drawtext=fontfile=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf:text='%{localtime\:%T}':fontsize=64:fontcolor=white:x=40:y=40" -f v4l2 -pix_fmt yuyv422 /dev/video2
```

Then send `source:v4l2:///dev/video2`. A finite file also works (`source:file:///tmp/photobooth-test.mp4`); the presentation repeats it. Send `photo` or `clip` with no timestamp to run the countdown immediately.

