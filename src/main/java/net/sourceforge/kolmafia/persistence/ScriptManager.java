package net.sourceforge.kolmafia.persistence;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONException;
import com.alibaba.fastjson2.JSONObject;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;
import net.java.dev.spellcast.utilities.DataUtilities;
import net.java.dev.spellcast.utilities.LockableListModel;
import net.java.dev.spellcast.utilities.SortedListModel;
import net.sourceforge.kolmafia.KoLConstants;
import net.sourceforge.kolmafia.StaticEntity;
import net.sourceforge.kolmafia.preferences.Preferences;
import net.sourceforge.kolmafia.scripts.git.GitManager;
import net.sourceforge.kolmafia.scripts.svn.SVNManager;
import net.sourceforge.kolmafia.utilities.ByteBufferUtilities;
import net.sourceforge.kolmafia.utilities.FileUtilities;
import org.tmatesoft.svn.core.SVNException;
import org.tmatesoft.svn.core.SVNURL;

public class ScriptManager {
  private static volatile boolean scriptsCompiled = false;

  private ScriptManager() {}

  public static final void compileScripts() {
    List<File> scripts = findScripts();

    synchronized (KoLConstants.scripts) {
      KoLConstants.scripts.clear();
      KoLConstants.scripts.addAll(scripts);
      scriptsCompiled = true;
    }
  }

  public static final List<File> getScripts() {
    if (!scriptsCompiled) {
      compileScripts();
    }

    synchronized (KoLConstants.scripts) {
      return List.copyOf(KoLConstants.scripts);
    }
  }

  private static List<File> findScripts() {
    List<File> scripts = new ArrayList<>();

    // Get the list of files in the current directory or build from MRU

    File[] scriptList = DataUtilities.listFiles(KoLConstants.SCRIPT_LOCATION);

    // Iterate through the files.
    //
    // Put the directories at the top, followed by non-directories.

    int directoryIndex = 0;

    for (File file : scriptList) {
      if (!ScriptManager.shouldAddScript(file)) {
        continue;
      }

      if (file.isDirectory()) {
        scripts.add(directoryIndex++, file);
      } else {
        scripts.add(file);
      }
    }

    return scripts;
  }

  public static final boolean shouldAddScript(final File script) {
    if (!script.isDirectory()) {
      return true;
    }

    File[] scriptList = DataUtilities.listFiles(script);

    if (scriptList == null || scriptList.length == 0) {
      return false;
    }

    for (File file : scriptList) {
      if (ScriptManager.shouldAddScript(file)) {
        return true;
      }
    }

    return false;
  }

  private static final SortedListModel<Script> installedScripts = new SortedListModel<>();
  private static final SortedListModel<Script> repoScripts = new SortedListModel<>();
  private static final String REPO_FILE_LOCATION =
      // this will change
      "https://raw.githubusercontent.com/kolmafia/kolmafia/main/data/SVN/svnrepo.json";

  public static void updateRepoScripts(boolean force) {
    File repoFile = KoLConstants.SVN_REPO_FILE;
    if (force || !repoFile.exists() || !Preferences.getBoolean("_svnRepoFileFetched")) {
      FileUtilities.downloadFile(REPO_FILE_LOCATION, KoLConstants.SVN_REPO_FILE, true);
      Preferences.setBoolean("_svnRepoFileFetched", true);
    }
    JSONArray jArray = ScriptManager.getJSONArray();
    updateRepoState(jArray);
  }

  private static JSONArray getJSONArray() {
    File repoFile = KoLConstants.SVN_REPO_FILE;

    if (!repoFile.exists()) {
      return null;
    } else {
      if (repoFile.length() <= 0) {
        repoFile.delete();
        return null;
      }
    }

    byte[] bytes = ByteBufferUtilities.read(repoFile);
    String string = new String(bytes, StandardCharsets.UTF_8);

    try {
      return JSON.parseArray(string);
    } catch (JSONException e) {
      // This file is evidently bad. Delete it so it doesn't keep causing problems.
      repoFile.delete();
      StaticEntity.printStackTrace(e);
    }

    return null;
  }

  private static void updateRepoState(JSONArray jArray) {
    repoScripts.clear();
    installedScripts.clear();
    if (jArray == null) return;

    HashSet<Path> knownScripts = new HashSet<>();

    for (var obj : jArray) {
      if (!(obj instanceof JSONObject jNext)) {
        throw new JSONException(
            "The JSON input file was not properly formatted: " + obj.toString());
      }

      Script script = new Script(jNext);
      script.checkInstalled();
      if (script.isInstalled()) {
        installedScripts.add(script);
        knownScripts.add(script.getScriptFolder());
      } else {
        repoScripts.add(script);
      }
    }

    try (Stream<Path> paths = Files.list(KoLConstants.SVN_LOCATION.toPath())) {
      paths
          .filter(Files::isDirectory)
          .filter(p -> !knownScripts.contains(p))
          .forEach(
              p -> {
                SVNURL repo;
                try {
                  repo = SVNManager.workingCopyToSVNURL(p.toFile());
                } catch (SVNException _) {
                  // not an SVN repo, continue
                  return;
                }
                installedScripts.add(new Script(p.getFileName().toString(), repo.toString(), p));
              });
    } catch (IOException _) {
      // failed to list folders, just continue
    }

    try (Stream<Path> paths = Files.list(KoLConstants.GIT_LOCATION.toPath())) {
      paths
          .filter(Files::isDirectory)
          .filter(p -> !knownScripts.contains(p))
          .forEach(
              p -> {
                var details = GitManager.getRepoDetails(p);
                if (details == null) {
                  // not a git repo, continue
                  return;
                }
                installedScripts.add(
                    new Script(
                        p.getFileName().toString(), details.repoUrl(), details.branchName(), p));
              });
    } catch (IOException _) {
      // failed to list folders, just continue
    }
  }

  public static LockableListModel<Script> getInstalledScripts() {
    return installedScripts;
  }

  public static LockableListModel<Script> getRepoScripts() {
    return repoScripts;
  }
}
