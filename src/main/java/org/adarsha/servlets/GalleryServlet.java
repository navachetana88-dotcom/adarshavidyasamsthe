package org.adarsha.servlets;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import org.adarsha.utils.Db;
import org.adarsha.utils.ImageStorage;
import org.adarsha.utils.Json;

@WebServlet(urlPatterns = {"/api/gallery", "/api/gallery/*", "/api/gallery/image/*"})
@MultipartConfig(
    fileSizeThreshold = 1024 * 1024,
    maxFileSize = 5 * 1024 * 1024,
    maxRequestSize = 6 * 1024 * 1024)
public class GalleryServlet extends HttpServlet {
  private static final Object GALLERY_UPLOAD_LOCK = new Object();

  @Override
  protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException {
    if (req.getPathInfo() != null) {
      if (!"/api/gallery/image".equals(req.getServletPath())) {
        res.sendError(HttpServletResponse.SC_NOT_FOUND);
        return;
      }
      sendImage(req, res);
      return;
    }

    String category = req.getParameter("category");
    category = category == null || category.isBlank() ? "activities" : category;
    if (!isValidCategory(category)) {
      Json.send(res, HttpServletResponse.SC_BAD_REQUEST,
          "{\"message\":\"Choose campus or activities as the gallery category.\"}");
      return;
    }

    String table = tableForCategory(category);
    StringBuilder body = new StringBuilder("[");
    try (Connection connection = Db.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "SELECT id,title,description,image_path,alt_text,event_date FROM " + table
                + " WHERE active=TRUE ORDER BY event_date DESC,id DESC")) {
      try (ResultSet rows = statement.executeQuery()) {
        boolean first = true;
        while (rows.next()) {
          if (!first) {
            body.append(',');
          }
          first = false;
          long id = rows.getLong("id");
          Date eventDate = rows.getDate("event_date");
          String storedPath = rows.getString("image_path");
          String imageUrl = ImageStorage.isStoredFilename(storedPath)
              ? req.getContextPath() + "/api/gallery/image/" + category + "/" + id
              : storedPath;
          body.append("{\"id\":").append(id)
              .append(",\"title\":").append(Json.quote(rows.getString("title")))
              .append(",\"description\":").append(Json.quote(rows.getString("description")))
              .append(",\"altText\":").append(Json.quote(rows.getString("alt_text")))
              .append(",\"eventDate\":").append(Json.quote(eventDate == null ? null : eventDate.toString()))
              .append(",\"imagePath\":").append(Json.quote(imageUrl))
              .append('}');
        }
      }
      body.append(']');
      Json.send(res, HttpServletResponse.SC_OK, body.toString());
    } catch (SQLException e) {
      getServletContext().log("Could not load gallery", e);
      Json.send(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
          "{\"message\":\"Gallery is temporarily unavailable\"}");
    }
  }

  @Override
  protected void doPost(HttpServletRequest req, HttpServletResponse res)
      throws IOException, ServletException {
    Path savedImage = null;
    boolean galleryEntrySaved = false;
    long id;
    try {
      req.setCharacterEncoding("UTF-8");
      String category = requiredField(req, "category", 20);
      if (!isValidCategory(category)) {
        throw new InvalidGalleryInputException("Choose Campus Gallery or Activities and Celebrations.");
      }
      String title = requiredField(req, "title", 180);
      String altText = requiredField(req, "altText", 255);
      String description = optionalField(req, "description", 2000);
      LocalDate eventDate = parseEventDate(req.getParameter("eventDate"));
      Part image = req.getPart("image");
      if (image == null || image.getSize() == 0) {
        throw new InvalidGalleryInputException("Choose a JPG or PNG image.");
      }
      if (image.getSize() > 5 * 1024 * 1024) {
        throw new InvalidGalleryInputException("Image must be 5 MB or smaller.");
      }

      Path galleryDirectory = ImageStorage.getDirectory(getServletContext(), "gallery");
      ImageStorage.StoredImage storedImage;
      try {
        storedImage = ImageStorage.store(image, galleryDirectory);
      } catch (ImageStorage.InvalidImageException e) {
        throw new InvalidGalleryInputException(e.getMessage(), e);
      }
      savedImage = storedImage.path();

      synchronized (GALLERY_UPLOAD_LOCK) {
        if (hasMatchingImageInOtherSection(category, savedImage)) {
          String otherSection = "campus".equals(category)
              ? "Activities and Celebrations" : "Campus Gallery";
          throw new DuplicateGalleryImageException(
              "This photo is already in " + otherSection + ". Choose a different photo.");
        }

        try (Connection connection = Db.getConnection()) {
          connection.setAutoCommit(false);
          try {
            try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO " + tableForCategory(category)
                    + "(title,description,image_path,alt_text,event_date,active) "
                    + "VALUES(?,?,?,?,?,TRUE)",
                PreparedStatement.RETURN_GENERATED_KEYS)) {
              statement.setString(1, title);
              statement.setString(2, description.isEmpty() ? null : description);
              statement.setString(3, storedImage.filename());
              statement.setString(4, altText);
              if (eventDate == null) {
                statement.setNull(5, Types.DATE);
              } else {
                statement.setDate(5, Date.valueOf(eventDate));
              }
              statement.executeUpdate();
              try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                  throw new SQLException("Gallery insert did not return an ID.");
                }
                id = keys.getLong(1);
              }
            }
            connection.commit();
            galleryEntrySaved = true;
          } catch (SQLException e) {
            try {
              connection.rollback();
            } catch (SQLException rollbackError) {
              e.addSuppressed(rollbackError);
            }
            throw e;
          }
        }
      }

    } catch (DuplicateGalleryImageException e) {
      if (!galleryEntrySaved) deleteSavedImage(savedImage);
      Json.send(res, HttpServletResponse.SC_CONFLICT,
          "{\"message\":" + Json.quote(e.getMessage()) + "}");
      return;
    } catch (InvalidGalleryInputException e) {
      if (!galleryEntrySaved) deleteSavedImage(savedImage);
      Json.send(res, HttpServletResponse.SC_BAD_REQUEST,
          "{\"message\":" + Json.quote(e.getMessage()) + "}");
      return;
    } catch (IllegalStateException e) {
      if (!galleryEntrySaved) deleteSavedImage(savedImage);
      Json.send(res, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
          "{\"message\":\"Image upload exceeds the 5 MB limit\"}");
      return;
    } catch (SQLException | IOException e) {
      if (!galleryEntrySaved) deleteSavedImage(savedImage);
      getServletContext().log("Could not save gallery photo", e);
      Json.send(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
          "{\"message\":\"Could not save photo. Check the database and upload-directory configuration.\"}");
      return;
    } catch (ServletException e) {
      if (!galleryEntrySaved) deleteSavedImage(savedImage);
      getServletContext().log("Could not process gallery upload", e);
      Json.send(res, HttpServletResponse.SC_BAD_REQUEST,
          "{\"message\":\"Choose a valid JPG or PNG image and try again\"}");
      return;
    }
    Json.send(res, HttpServletResponse.SC_CREATED,
        "{\"id\":" + id + ",\"message\":\"Photo added\"}");
  }

  private boolean hasMatchingImageInOtherSection(String category, Path savedImage)
      throws IOException, SQLException {
    String otherTable = "campus".equals(category) ? "activities_gallery" : "campus_gallery";
    String uploadedHash = ImageStorage.sha256(savedImage);
    Path galleryDirectory = ImageStorage.getDirectory(getServletContext(), "gallery");
    try (Connection connection = Db.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "SELECT image_path FROM " + otherTable + " WHERE active=TRUE");
        ResultSet rows = statement.executeQuery()) {
      while (rows.next()) {
        String filename = rows.getString("image_path");
        if (!ImageStorage.isStoredFilename(filename)) {
          continue;
        }
        Path existingImage = galleryDirectory.resolve(filename);
        if (Files.isRegularFile(existingImage)
            && uploadedHash.equals(ImageStorage.sha256(existingImage))) {
          return true;
        }
      }
    }
    return false;
  }

  @Override
  protected void doDelete(HttpServletRequest req, HttpServletResponse res) throws IOException {
    String pathInfo = req.getPathInfo();
    if (pathInfo == null || !pathInfo.matches("/(campus|activities)/[0-9]+")) {
      Json.send(res, HttpServletResponse.SC_NOT_FOUND, "{\"message\":\"Photo not found\"}");
      return;
    }

    int separator = pathInfo.indexOf('/', 1);
    String category = pathInfo.substring(1, separator);
    String table = tableForCategory(category);
    long id;
    try {
      id = Long.parseLong(pathInfo.substring(separator + 1));
    } catch (NumberFormatException e) {
      Json.send(res, HttpServletResponse.SC_NOT_FOUND, "{\"message\":\"Photo not found\"}");
      return;
    }

    String filename;
    try (Connection connection = Db.getConnection()) {
      try (PreparedStatement statement = connection.prepareStatement(
          "SELECT image_path FROM " + table + " WHERE id=?")) {
        statement.setLong(1, id);
        try (ResultSet row = statement.executeQuery()) {
          if (!row.next()) {
            Json.send(res, HttpServletResponse.SC_NOT_FOUND, "{\"message\":\"Photo not found\"}");
            return;
          }
          filename = row.getString("image_path");
        }
      }
      try (PreparedStatement statement = connection.prepareStatement(
          "DELETE FROM " + table + " WHERE id=?")) {
        statement.setLong(1, id);
        statement.executeUpdate();
      }
    } catch (SQLException e) {
      getServletContext().log("Could not delete gallery photo " + id, e);
      Json.send(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
          "{\"message\":\"Could not delete photo. Please try again.\"}");
      return;
    }

    if (ImageStorage.isStoredFilename(filename)) {
      try {
        Files.deleteIfExists(ImageStorage.getDirectory(getServletContext(), "gallery").resolve(filename));
      } catch (IOException e) {
        getServletContext().log("Photo " + id + " was removed but its image file could not be deleted", e);
        Json.send(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
            "{\"removed\":true,\"message\":\"Photo was removed from the gallery, but its image file could not be deleted.\"}");
        return;
      }
    }
    Json.send(res, HttpServletResponse.SC_OK, "{\"message\":\"Photo deleted\"}");
  }

  private void sendImage(HttpServletRequest req, HttpServletResponse res) throws IOException {
    String pathInfo = req.getPathInfo();
    if (pathInfo == null || !pathInfo.matches("/(campus|activities)/[0-9]+")) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }

    int separator = pathInfo.indexOf('/', 1);
    String category = pathInfo.substring(1, separator);
    String table = tableForCategory(category);
    long id;
    try {
      id = Long.parseLong(pathInfo.substring(separator + 1));
    } catch (NumberFormatException e) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }

    String filename;
    try (Connection connection = Db.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "SELECT image_path FROM " + table + " WHERE id=? AND active=TRUE")) {
      statement.setLong(1, id);
      try (ResultSet row = statement.executeQuery()) {
        if (!row.next()) {
          res.sendError(HttpServletResponse.SC_NOT_FOUND);
          return;
        }
        filename = row.getString("image_path");
      }
    } catch (SQLException e) {
      getServletContext().log("Could not load gallery image metadata", e);
      res.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
      return;
    }

    if (!ImageStorage.isStoredFilename(filename)) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }

    Path imagePath = ImageStorage.getDirectory(getServletContext(), "gallery").resolve(filename);
    if (!Files.isRegularFile(imagePath)) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }

    String contentType = filename.endsWith(".png") ? "image/png" : "image/jpeg";
    res.setStatus(HttpServletResponse.SC_OK);
    res.setContentType(contentType);
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("Cache-Control", "public, max-age=3600");
    res.setContentLengthLong(Files.size(imagePath));
    try (InputStream input = Files.newInputStream(imagePath)) {
      input.transferTo(res.getOutputStream());
    }
  }

  private String requiredField(HttpServletRequest req, String name, int maximumLength)
      throws InvalidGalleryInputException {
    String value = optionalField(req, name, maximumLength);
    if (value.isEmpty()) {
      throw new InvalidGalleryInputException("Complete all required photo details.");
    }
    return value;
  }

  private boolean isValidCategory(String category) {
    return "campus".equals(category) || "activities".equals(category);
  }

  private String tableForCategory(String category) {
    return "campus".equals(category) ? "campus_gallery" : "activities_gallery";
  }

  private String optionalField(HttpServletRequest req, String name, int maximumLength)
      throws InvalidGalleryInputException {
    String value = req.getParameter(name);
    value = value == null ? "" : value.trim();
    if (value.length() > maximumLength) {
      throw new InvalidGalleryInputException(name + " is too long.");
    }
    if (value.chars().anyMatch(character ->
        character < 0x20 && character != '\n' && character != '\r')) {
      throw new InvalidGalleryInputException(name + " contains unsupported characters.");
    }
    return value;
  }

  private LocalDate parseEventDate(String value) throws InvalidGalleryInputException {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      LocalDate date = LocalDate.parse(value);
      if (date.getYear() < 1000 || date.getYear() > 9999) {
        throw new InvalidGalleryInputException("Enter a valid event date.");
      }
      return date;
    } catch (DateTimeParseException e) {
      throw new InvalidGalleryInputException("Enter a valid event date.", e);
    }
  }

  private void deleteSavedImage(Path image) {
    if (image == null) {
      return;
    }
    try {
      Files.deleteIfExists(image);
    } catch (IOException e) {
      getServletContext().log("Could not remove an unreferenced gallery image", e);
    }
  }

  private static class InvalidGalleryInputException extends Exception {
    private InvalidGalleryInputException(String message) {
      super(message);
    }

    private InvalidGalleryInputException(String message, Throwable cause) {
      super(message, cause);
    }
  }

  private static class DuplicateGalleryImageException extends Exception {
    private DuplicateGalleryImageException(String message) {
      super(message);
    }
  }
}
