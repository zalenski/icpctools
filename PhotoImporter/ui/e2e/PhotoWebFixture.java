package org.icpc.tools.cds.photos;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import javax.imageio.ImageIO;
import org.icpc.tools.photoimporter.PhotoWebServer;

public class PhotoWebFixture {
	public static void main(String[] args) throws Exception {
		Path work = Path.of(args[0]);
		Path source = Files.createDirectories(work.resolve("source"));
		for (int i = 1; i <= 2; i++) {
			picture(source.resolve("team-" + i + ".png"), i);
		}
		PhotoApiTestServer cds = new PhotoApiTestServer(work.resolve("cds").toFile());
		for (int i = 1; i <= 2; i++) {
			Path file = work.resolve("old-" + i + ".png");
			picture(file, i + 2);
			try (var input = Files.newInputStream(file)) {
				cds.store.upload("photos", file.getFileName().toString(), input, false);
			}
		}
		Properties settings = new Properties();
		settings.setProperty("cds", cds.uri().toString());
		settings.setProperty("user", "admin");
		settings.setProperty("password", "password");
		settings.setProperty("source", source.toString());
		settings.setProperty("catalog", "photos");
		Path config = work.resolve("settings.properties");
		try (var writer = Files.newBufferedWriter(config)) {
			settings.store(writer, "Test fixture");
		}
		PhotoWebServer ui = new PhotoWebServer(config.toFile(), 8788, Path.of("PhotoImporter/ui/build"));
		Runtime.getRuntime().addShutdownHook(new Thread(() -> { ui.close(); cds.close(); }));
		System.out.println(ui.uri());
		new CountDownLatch(1).await();
	}

	private static void picture(Path file, int number) throws Exception {
		BufferedImage image = new BufferedImage(1000, 650, BufferedImage.TYPE_INT_RGB);
		var graphics = image.createGraphics();
		graphics.setColor(new Color(20 + number * 35, 55 + number * 20, 130));
		graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
		graphics.setColor(Color.WHITE);
		graphics.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 80));
		graphics.drawString("Photo " + number, 300, 350);
		graphics.dispose();
		ImageIO.write(image, "png", file.toFile());
	}
}
