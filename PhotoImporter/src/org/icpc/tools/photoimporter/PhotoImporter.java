package org.icpc.tools.photoimporter;

import java.io.IOException;
import java.io.PrintStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Imports images into CDS photo catalogs from command-line arguments. */
public final class PhotoImporter {
	public record Options(String cds, String user, String password, String source, String catalog,
			Integer maxWidth, Integer maxHeight, boolean overwrite, boolean dryRun, boolean insecure,
			boolean deleteOther, boolean force, String flickrKey, String tag) {
		public CDSPhotoClient client() throws IOException {
			return new CDSPhotoClient(cds, user, password, insecure);
		}
	}

	public static void main(String[] args) throws Exception {
		run(args, System.out);
	}

	static void run(String[] args, PrintStream out) throws Exception {
		Map<String, String> values = new HashMap<>();
		Set<String> flags = Set.of("overwrite", "dry-run", "insecure-cds", "delete-other", "force");
		Set<String> arguments = Set.of("cds", "user", "password", "source", "catalog", "max-width", "max-height", "flickr-key", "tag");
		for (int i = 0; i < args.length; i++) {
			String key = args[i].startsWith("--") ? args[i].substring(2) : "";
			if (key.equals("help")) {
				out.println("PhotoImporter --cds URL --user USER --password PASSWORD --source PATH [--catalog NAME]");
				out.println("  --flickr-key KEY [--tag TAG]   Import a Flickr album URL or flickr://album/ID");
				out.println("  --max-width N --max-height N   Scale down before upload (zero means no limit)");
				out.println("  --overwrite --dry-run --insecure-cds");
				out.println("  --delete-other                 List files not in this import and ask before deleting");
				out.println("  --force                        Confirm --delete-other without an interactive prompt");
				return;
			}
			if (flags.contains(key)) {
				values.put(key, "true");
			} else if (arguments.contains(key) && i + 1 < args.length) {
				values.put(key, args[++i]);
			} else {
				throw new IllegalArgumentException("Unknown or incomplete option; use --help");
			}
		}
		Options options = options(values);
		CDSPhotoClient cds = options.client();
		PhotoSync.Result result = execute(options, cds, out::println);
		out.println(result.uploaded() + " uploaded, " + result.unchanged() + " unchanged, "
				+ result.skipped() + " skipped, " + result.failed() + " failed");
		if (result.failed() != 0) {
			throw new IOException("Photo import had errors; no files will be deleted");
		}
		if (options.deleteOther() && !result.otherFiles().isEmpty()) {
			out.println("Files in " + options.catalog() + " not in this import:");
			for (var file : result.otherFiles()) {
				out.println("  " + file.name() + " (" + file.size() + " bytes)");
			}
			if (!options.dryRun()) {
				boolean confirmed = options.force();
				if (!confirmed && System.console() != null) {
					confirmed = "yes".equalsIgnoreCase(System.console().readLine("Delete these files? Type yes: "));
				}
				if (confirmed) {
					PhotoSync.delete(cds, options.catalog(), result.otherFiles());
				} else {
					out.println("Nothing deleted. Use --force with --delete-other to confirm without a terminal.");
				}
			}
		}
	}

	public static Options options(Map<String, String> values) {
		for (String key : List.of("cds", "user", "password")) {
			if (values.getOrDefault(key, "").isEmpty()) {
				throw new IllegalArgumentException("Missing --" + key);
			}
		}
		String catalog = values.getOrDefault("catalog", "photos");
		if (catalog.isBlank()) {
			catalog = "photos";
		}
		if (!catalog.startsWith("photos-") && !catalog.equals("photos")) {
			catalog = "photos-" + catalog;
		}
		if (!catalog.matches("photos(?:-[A-Za-z0-9_-]+)?")) {
			throw new IllegalArgumentException("Invalid photo catalog");
		}
		return new Options(values.get("cds"), values.get("user"), values.get("password"), values.getOrDefault("source", ""), catalog,
				limit(values.get("max-width")), limit(values.get("max-height")), flag(values, "overwrite"),
				flag(values, "dry-run"), flag(values, "insecure-cds"), flag(values, "delete-other"), flag(values, "force"), values.get("flickr-key"), values.get("tag"));
	}

	public static PhotoSync.Result execute(Options options, CDSPhotoClient cds, java.util.function.Consumer<String> output)
			throws IOException {
		return PhotoSync.run(cds, options.catalog(), photos(options), options.maxWidth(), options.maxHeight(),
				options.overwrite(), options.dryRun(), output);
	}

	static List<Photo> photos(Options options) throws IOException {
		if (options.source().isBlank()) {
			throw new IllegalArgumentException("Missing --source");
		}
		if (options.source().startsWith("flickr:") || options.source().startsWith("https:") || options.source().startsWith("http:")) {
			return FlickrPhotoSource.list(options.source(), options.flickrKey(), options.tag());
		}
		Path source = options.source().startsWith("file:") ? Path.of(URI.create(options.source())) : Path.of(options.source());
		List<Photo> photos = new ArrayList<>();
		try (var paths = Files.isDirectory(source) ? Files.list(source) : java.util.stream.Stream.of(source)) {
			for (Path path : (Iterable<Path>) paths.sorted()::iterator) {
				if (Files.isRegularFile(path)) {
					photos.add(new Photo(path.getFileName().toString(), path.toAbsolutePath().toUri()));
				} else if (!Files.exists(path)) {
					throw new IOException("Local source does not exist");
				}
			}
		}
		return photos;
	}

	private static Integer limit(String value) {
		if (value == null || value.isBlank() || value.equals("0")) {
			return null;
		}
		int number = Integer.parseInt(value);
		if (number < 0) {
			throw new IllegalArgumentException("Size limits must be non-negative");
		}
		return number;
	}

	private static boolean flag(Map<String, String> values, String name) {
		return Boolean.parseBoolean(values.get(name));
	}
}
