package internal.helpers;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;

import net.sourceforge.kolmafia.KoLConstants;

public class Utilities {

  public static void verboseDelete(Path deleteMePath) {
    String fileName = deleteMePath.toString();
    if (Files.exists(deleteMePath)) {
      try {
        Files.delete(deleteMePath);
        boolean deleted = !Files.exists(deleteMePath);
        if (!deleted) {
          System.out.println(
            fileName
              + " not deleted but no exception thrown. Still exists? "
              + Files.exists(deleteMePath));
        }
      } catch (Exception e) {
        System.out.println(fileName + " not deleted with exception " + e);
      }
    }
  }

  public static void verboseDelete(String name) {
    File deleteMe = new File(name);
    verboseDelete(deleteMe);
  }

  public static void verboseDelete(File deleteMe) {
    Path deleteMePath = Paths.get(deleteMe.getAbsolutePath());
    verboseDelete(deleteMePath);
  }

  public static void deleteSerFiles(String username) {
    String part = username.toLowerCase();
    Path dest = Paths.get(KoLConstants.ROOT_LOCATION + "/data/" + part + "_queue.ser");
    verboseDelete(dest);
    dest = Paths.get(KoLConstants.ROOT_LOCATION + "/data/" + part + "_turns.ser");
    verboseDelete(dest);
  }

  public static void deleteChatAndContents() {
    Path root = Paths.get(KoLConstants.ROOT_LOCATION + "/chats/");
    try (var walker = Files.walk(root)) {
      walker.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(System.out::println);
    } catch (IOException e) {
      System.out.println(
        "Unexpected exception when walking " + root + " for deletions: " + e.getMessage());
    }
    try (var walker = Files.walk(root)) {
      walker.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(Utilities::verboseDelete);
    } catch (IOException e) {
      System.out.println(
        "Unexpected exception when walking " + root + " for deletions: " + e.getMessage());
    }
  }
}
