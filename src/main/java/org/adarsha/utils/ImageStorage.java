package org.adarsha.utils;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;
import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.Part;

public final class ImageStorage {
  private static final long MAX_IMAGE_PIXELS = 16_777_216L;

  private ImageStorage() {}

  public static String sha256(Path image) throws IOException {
    MessageDigest digest;
    try {
      digest = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IOException("SHA-256 is unavailable.", e);
    }

    try (InputStream input = Files.newInputStream(image)) {
      byte[] buffer = new byte[8192];
      int length;
      while ((length = input.read(buffer)) != -1) {
        digest.update(buffer, 0, length);
      }
    }

    char[] digits = "0123456789abcdef".toCharArray();
    byte[] bytes = digest.digest();
    char[] hash = new char[bytes.length * 2];
    for (int i = 0; i < bytes.length; i++) {
      int value = bytes[i] & 0xff;
      hash[i * 2] = digits[value >>> 4];
      hash[i * 2 + 1] = digits[value & 0x0f];
    }
    return new String(hash);
  }

  public static Path getDirectory(ServletContext context, String category) throws IOException {
    if (category == null || !category.matches("[a-z]{1,32}")) {
      throw new IllegalArgumentException("Invalid upload category.");
    }

    String configuredRoot = System.getenv("ADARSHA_UPLOAD_DIR");
    Path uploadRoot = configuredRoot == null || configuredRoot.isBlank()
        ? Path.of(System.getProperty("user.home"), "adarsha-uploads")
        : Path.of(configuredRoot);
    Path directory = uploadRoot.resolve(category).toAbsolutePath().normalize();
    Files.createDirectories(directory);
    Path realDirectory = directory.toRealPath();

    String deployedRoot = context.getRealPath("/");
    if (deployedRoot != null) {
      Path realWebRoot = Path.of(deployedRoot).toRealPath();
      if (realDirectory.startsWith(realWebRoot)) {
        throw new IOException("Image uploads must be outside the deployed web root.");
      }
    }
    return realDirectory;
  }

  public static StoredImage store(Part part, Path directory)
      throws IOException, InvalidImageException {
    Path temporaryFile = Files.createTempFile(directory, "image-", ".tmp");
    boolean stored = false;
    try {
      BufferedImage decodedImage;
      String format;
      try (InputStream input = part.getInputStream();
          ImageInputStream imageInput = ImageIO.createImageInputStream(input)) {
        if (imageInput == null) {
          throw new InvalidImageException("The selected file is not a readable image.");
        }
        Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInput);
        if (!readers.hasNext()) {
          throw new InvalidImageException("Only JPG and PNG images are supported.");
        }
        ImageReader reader = readers.next();
        try {
          reader.setInput(imageInput, true, true);
          format = reader.getFormatName().toLowerCase(Locale.ROOT);
          if (!"jpeg".equals(format) && !"png".equals(format)) {
            throw new InvalidImageException("Only JPG and PNG images are supported.");
          }
          int width;
          int height;
          try {
            width = reader.getWidth(0);
            height = reader.getHeight(0);
          } catch (IIOException e) {
            throw new InvalidImageException("The selected image is invalid.", e);
          }
          if (width <= 0 || height <= 0 || (long) width * height > MAX_IMAGE_PIXELS) {
            throw new InvalidImageException("Image dimensions must not exceed 16 megapixels.");
          }
          try {
            decodedImage = reader.read(0);
          } catch (IIOException e) {
            throw new InvalidImageException("The selected image is invalid.", e);
          }
          if (decodedImage == null) {
            throw new InvalidImageException("The selected image is invalid.");
          }
        } finally {
          reader.dispose();
        }
      } catch (IIOException e) {
        throw new InvalidImageException("The selected file is not a valid image.", e);
      }

      if (!ImageIO.write(decodedImage, format, temporaryFile.toFile())) {
        throw new IOException("No image encoder is available for " + format + ".");
      }

      String extension = "jpeg".equals(format) ? ".jpg" : ".png";
      String filename = UUID.randomUUID() + extension;
      Path destination = directory.resolve(filename);
      try {
        Files.move(temporaryFile, destination, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(temporaryFile, destination);
      }
      stored = true;
      return new StoredImage(filename, destination);
    } finally {
      if (!stored) {
        Files.deleteIfExists(temporaryFile);
      }
    }
  }

  public static boolean isStoredFilename(String filename) {
    return filename != null && filename.matches(
        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)");
  }

  public record StoredImage(String filename, Path path) {}

  public static class InvalidImageException extends Exception {
    public InvalidImageException(String message) {
      super(message);
    }

    public InvalidImageException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
