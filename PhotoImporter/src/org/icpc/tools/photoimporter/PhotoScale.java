package org.icpc.tools.photoimporter;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.IIOException;

import org.icpc.tools.contest.model.internal.ImageScaler;

/** Decodes images and fits display copies within optional size limits. */
public final class PhotoScale {
	public record Size(int width, int height) { }

	static final class InvalidImageException extends IOException {
		private static final long serialVersionUID = 1L;
		InvalidImageException(String message) { super(message); }
	}

	public static Size fit(int width, int height, Integer maxWidth, Integer maxHeight) {
		double scale = 1;
		if (maxWidth != null && maxWidth > 0) {
			scale = Math.min(scale, maxWidth / (double) width);
		}
		if (maxHeight != null && maxHeight > 0) {
			scale = Math.min(scale, maxHeight / (double) height);
		}
		return new Size(Math.max(1, (int) (width * scale)), Math.max(1, (int) (height * scale)));
	}

	public static void writeDisplay(File original, File display, Integer maxWidth, Integer maxHeight) throws IOException {
		BufferedImage image;
		try {
			image = ImageIO.read(original);
		} catch (IIOException e) {
			throw new InvalidImageException("Could not decode image");
		}
		if (image == null) {
			throw new InvalidImageException("Not a supported image");
		}
		BufferedImage output = image;
		try {
			Size size = fit(image.getWidth(), image.getHeight(), maxWidth, maxHeight);
			if (size.width() == image.getWidth() && size.height() == image.getHeight()) {
				Files.copy(original.toPath(), display.toPath(), StandardCopyOption.REPLACE_EXISTING);
				return;
			}
			output = ImageScaler.scaleImage(image, size.width(), size.height());
			String name = display.getName().toLowerCase(Locale.ROOT);
			String format = name.endsWith(".png") ? "png" : name.endsWith(".gif") ? "gif" : "jpg";
			if (format.equals("jpg") && output.getColorModel().hasAlpha()) {
				BufferedImage rgb = new BufferedImage(output.getWidth(), output.getHeight(), BufferedImage.TYPE_INT_RGB);
				var graphics = rgb.createGraphics();
				try {
					graphics.setColor(Color.WHITE);
					graphics.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
					graphics.drawImage(output, 0, 0, null);
				} finally { graphics.dispose(); }
				if (output != image) { output.flush(); }
				output = rgb;
			}
			if (!ImageIO.write(output, format, display)) {
				throw new IOException("No image writer for " + format);
			}
		} finally {
			if (output != image) { output.flush(); }
			image.flush();
		}
	}
}
