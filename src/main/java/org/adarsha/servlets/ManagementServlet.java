package org.adarsha.servlets;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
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

@WebServlet(urlPatterns = {"/api/management", "/api/management/*", "/api/management/image/*"})
@MultipartConfig(
    fileSizeThreshold = 1024 * 1024,
    maxFileSize = 5 * 1024 * 1024,
    maxRequestSize = 6 * 1024 * 1024)
public class ManagementServlet extends HttpServlet {
  @Override
  protected void doGet(HttpServletRequest req, HttpServletResponse res) throws IOException {
    if (req.getPathInfo() != null) {
      if (!"/api/management/image".equals(req.getServletPath())) {
        res.sendError(HttpServletResponse.SC_NOT_FOUND);
        return;
      }
      sendImage(req, res);
      return;
    }

    StringBuilder body = new StringBuilder("[");
    try (Connection connection = Db.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "SELECT id,name,designation,image_path FROM management_profiles "
                + "ORDER BY sort_order,id");
        ResultSet rows = statement.executeQuery()) {
      boolean first = true;
      while (rows.next()) {
        if (!first) body.append(',');
        first = false;
        long id = rows.getLong("id");
        body.append("{\"id\":").append(id)
            .append(",\"name\":").append(Json.quote(rows.getString("name")))
            .append(",\"designation\":").append(Json.quote(rows.getString("designation")))
            .append(",\"imagePath\":")
            .append(Json.quote(req.getContextPath() + "/api/management/image/" + id))
            .append('}');
      }
      body.append(']');
      Json.send(res, HttpServletResponse.SC_OK, body.toString());
    } catch (SQLException e) {
      getServletContext().log("Could not load management profiles", e);
      Json.send(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
          "{\"message\":\"Management profiles are temporarily unavailable\"}");
    }
  }

  @Override
  protected void doPost(HttpServletRequest req, HttpServletResponse res)
      throws IOException, ServletException {
    if (req.getPathInfo() != null) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }

    Path savedImage = null;
    boolean profileSaved = false;
    long id;
    try {
      req.setCharacterEncoding("UTF-8");
      String name = requiredField(req, "name", 120);
      String designation = requiredField(req, "designation", 160);
      Part image = req.getPart("image");
      if (image == null || image.getSize() == 0) {
        throw new InvalidManagementInputException("Choose a JPG or PNG portrait.");
      }
      if (image.getSize() > 5 * 1024 * 1024) {
        throw new InvalidManagementInputException("Portrait must be 5 MB or smaller.");
      }

      ImageStorage.StoredImage storedImage;
      try {
        Path directory = ImageStorage.getDirectory(getServletContext(), "management");
        storedImage = ImageStorage.store(image, directory);
      } catch (ImageStorage.InvalidImageException e) {
        throw new InvalidManagementInputException(e.getMessage(), e);
      }
      savedImage = storedImage.path();

      try (Connection connection = Db.getConnection()) {
        connection.setAutoCommit(false);
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO management_profiles(name,designation,image_path) VALUES(?,?,?)",
            PreparedStatement.RETURN_GENERATED_KEYS)) {
          statement.setString(1, name);
          statement.setString(2, designation);
          statement.setString(3, storedImage.filename());
          statement.executeUpdate();
          try (ResultSet keys = statement.getGeneratedKeys()) {
            if (!keys.next()) {
              throw new SQLException("Management profile insert did not return an ID.");
            }
            id = keys.getLong(1);
          }
          connection.commit();
          profileSaved = true;
        } catch (SQLException e) {
          try {
            connection.rollback();
          } catch (SQLException rollbackError) {
            e.addSuppressed(rollbackError);
          }
          throw e;
        }
      }
    } catch (InvalidManagementInputException e) {
      if (!profileSaved) deleteSavedImage(savedImage);
      Json.send(res, HttpServletResponse.SC_BAD_REQUEST,
          "{\"message\":" + Json.quote(e.getMessage()) + "}");
      return;
    } catch (IllegalStateException e) {
      if (!profileSaved) deleteSavedImage(savedImage);
      Json.send(res, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
          "{\"message\":\"Portrait upload exceeds the 5 MB limit\"}");
      return;
    } catch (SQLException | IOException e) {
      if (!profileSaved) deleteSavedImage(savedImage);
      getServletContext().log("Could not save management profile", e);
      Json.send(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
          "{\"message\":\"Could not save profile. Check the database and upload-directory configuration.\"}");
      return;
    } catch (ServletException e) {
      if (!profileSaved) deleteSavedImage(savedImage);
      getServletContext().log("Could not process management portrait", e);
      Json.send(res, HttpServletResponse.SC_BAD_REQUEST,
          "{\"message\":\"Choose a valid JPG or PNG portrait and try again\"}");
      return;
    }

    Json.send(res, HttpServletResponse.SC_CREATED,
        "{\"id\":" + id + ",\"message\":\"Management profile added\"}");
  }

  @Override
  protected void doDelete(HttpServletRequest req, HttpServletResponse res) throws IOException {
    String pathInfo = req.getPathInfo();
    if (pathInfo == null || !pathInfo.matches("/[0-9]+")) {
      Json.send(res, HttpServletResponse.SC_NOT_FOUND, "{\"message\":\"Profile not found\"}");
      return;
    }

    long id;
    try {
      id = Long.parseLong(pathInfo.substring(1));
    } catch (NumberFormatException e) {
      Json.send(res, HttpServletResponse.SC_NOT_FOUND, "{\"message\":\"Profile not found\"}");
      return;
    }

    String filename;
    try (Connection connection = Db.getConnection()) {
      try (PreparedStatement statement = connection.prepareStatement(
          "SELECT image_path FROM management_profiles WHERE id=?")) {
        statement.setLong(1, id);
        try (ResultSet row = statement.executeQuery()) {
          if (!row.next()) {
            Json.send(res, HttpServletResponse.SC_NOT_FOUND, "{\"message\":\"Profile not found\"}");
            return;
          }
          filename = row.getString("image_path");
        }
      }
      try (PreparedStatement statement = connection.prepareStatement(
          "DELETE FROM management_profiles WHERE id=?")) {
        statement.setLong(1, id);
        statement.executeUpdate();
      }
    } catch (SQLException e) {
      getServletContext().log("Could not delete management profile " + id, e);
      Json.send(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
          "{\"message\":\"Could not delete profile. Please try again.\"}");
      return;
    }

    if (ImageStorage.isStoredFilename(filename)) {
      try {
        Files.deleteIfExists(
            ImageStorage.getDirectory(getServletContext(), "management").resolve(filename));
      } catch (IOException e) {
        getServletContext().log(
            "Profile " + id + " was removed but its portrait file could not be deleted", e);
        Json.send(res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
            "{\"removed\":true,\"message\":\"Profile was removed, but its portrait file could not be deleted.\"}");
        return;
      }
    }
    Json.send(res, HttpServletResponse.SC_OK, "{\"message\":\"Management profile deleted\"}");
  }

  private void sendImage(HttpServletRequest req, HttpServletResponse res) throws IOException {
    String pathInfo = req.getPathInfo();
    if (pathInfo == null || !pathInfo.matches("/[0-9]+")) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }

    String filename;
    try (Connection connection = Db.getConnection();
        PreparedStatement statement = connection.prepareStatement(
            "SELECT image_path FROM management_profiles WHERE id=?")) {
      statement.setLong(1, Long.parseLong(pathInfo.substring(1)));
      try (ResultSet row = statement.executeQuery()) {
        if (!row.next()) {
          res.sendError(HttpServletResponse.SC_NOT_FOUND);
          return;
        }
        filename = row.getString("image_path");
      }
    } catch (NumberFormatException e) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    } catch (SQLException e) {
      getServletContext().log("Could not load management portrait metadata", e);
      res.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
      return;
    }

    if (!ImageStorage.isStoredFilename(filename)) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }

    Path imagePath = ImageStorage.getDirectory(getServletContext(), "management").resolve(filename);
    if (!Files.isRegularFile(imagePath)) {
      res.sendError(HttpServletResponse.SC_NOT_FOUND);
      return;
    }

    res.setStatus(HttpServletResponse.SC_OK);
    res.setContentType(filename.endsWith(".png") ? "image/png" : "image/jpeg");
    res.setHeader("X-Content-Type-Options", "nosniff");
    res.setHeader("Cache-Control", "public, max-age=3600");
    res.setContentLengthLong(Files.size(imagePath));
    try (InputStream input = Files.newInputStream(imagePath)) {
      input.transferTo(res.getOutputStream());
    }
  }

  private String requiredField(HttpServletRequest req, String field, int maximumLength)
      throws InvalidManagementInputException {
    String value = req.getParameter(field);
    value = value == null ? "" : value.trim();
    if (value.isEmpty()) {
      throw new InvalidManagementInputException("Enter a name and designation.");
    }
    if (value.length() > maximumLength) {
      throw new InvalidManagementInputException(field + " is too long.");
    }
    if (value.chars().anyMatch(character -> character < 0x20)) {
      throw new InvalidManagementInputException(field + " contains unsupported characters.");
    }
    return value;
  }

  private void deleteSavedImage(Path image) {
    if (image == null) return;
    try {
      Files.deleteIfExists(image);
    } catch (IOException e) {
      getServletContext().log("Could not remove an unreferenced management portrait", e);
    }
  }

  private static class InvalidManagementInputException extends Exception {
    private InvalidManagementInputException(String message) {
      super(message);
    }

    private InvalidManagementInputException(String message, Throwable cause) {
      super(message, cause);
    }
  }
}
