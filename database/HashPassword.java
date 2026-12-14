import java.io.Console;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class HashPassword {
  private static final int ITERATIONS = 210_000;
  private static final int HASH_BITS = 256;

  private HashPassword() {}

  public static void main(String[] args) throws Exception {
    Console console = System.console();
    if (console == null) {
      throw new IllegalStateException("Run this utility from Command Prompt.");
    }

    char[] password = console.readPassword("New admin password: ");
    char[] confirmation = console.readPassword("Confirm password: ");
    if (password == null || confirmation == null) {
      if (password != null) {
        Arrays.fill(password, '\0');
      }
      if (confirmation != null) {
        Arrays.fill(confirmation, '\0');
      }
      throw new IllegalStateException("Password input was interrupted.");
    }

    try {
      if (password.length < 12) {
        throw new IllegalArgumentException("Use a password with at least 12 characters.");
      }
      if (!Arrays.equals(password, confirmation)) {
        throw new IllegalArgumentException("The passwords do not match.");
      }

      byte[] salt = new byte[16];
      new SecureRandom().nextBytes(salt);
      PBEKeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, HASH_BITS);
      byte[] hash;
      try {
        hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).getEncoded();
      } finally {
        spec.clearPassword();
      }

      System.out.println("PBKDF2$" + Base64.getEncoder().encodeToString(salt)
          + "$" + Base64.getEncoder().encodeToString(hash));
    } finally {
      Arrays.fill(password, '\0');
      Arrays.fill(confirmation, '\0');
    }
  }
}
