package com.foxdebug.acode.sdcard;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.FileObserver;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;
import androidx.documentfile.provider.DocumentFile;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;

import com.foxdebug.acode.runtime.BridgeContext;
import com.foxdebug.acode.runtime.Callback;
import com.foxdebug.acode.runtime.Service;
import com.foxdebug.acode.runtime.Payload;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class SDcard extends Service {

  private int mode;
  private int SDK_INT = android.os.Build.VERSION.SDK_INT;
  private int REQUEST_CODE;
  private final int ACCESS_INTENT = 6000;
  private final int DOCUMENT_TREE = 6001;
  private final int OPEN_DOCUMENT = 6002;
  private final int PICK_FROM_GALLERY = 6003;
  private final String SEPARATOR = "::";
  private StorageManager storageManager;
  private Context context;
  private Activity activity;
  private ContentResolver contentResolver;
  private DocumentFile originalRootFile;
  private Callback activityResultCallback;
  private HashMap<String, MyFileObserver> fileObservers = new HashMap();
  private WorkspaceIndex workspaceIndex;
  private final HashMap<String, TerminalStage> terminalStages = new HashMap<>();

  private static class TerminalStage {
    final DocumentFile sourceRoot;
    final DocumentFile sourceFile;
    final File stagedRoot;
    final File stagedFile;
    final boolean singleFile;
    TerminalStage(DocumentFile sourceRoot, DocumentFile sourceFile, File stagedRoot, File stagedFile, boolean singleFile) {
      this.sourceRoot = sourceRoot;
      this.sourceFile = sourceFile;
      this.stagedRoot = stagedRoot;
      this.stagedFile = stagedFile;
      this.singleFile = singleFile;
    }
  }

  public void initialize(BridgeContext bridgeContext) {
    super.initialize(bridgeContext);
    this.REQUEST_CODE = this.ACCESS_INTENT;
    this.context = bridgeContext.getWebActivity();
    this.activity = bridgeContext.getWebActivity();
    this.contentResolver = this.context.getContentResolver();
    this.workspaceIndex = new WorkspaceIndex(this.context);
    this.storageManager = (StorageManager) this.activity.getSystemService(
        Context.STORAGE_SERVICE
      );
  }

  public boolean execute(
    String action,
    JSONArray args,
    Callback callback
  ) throws JSONException {
    String arg1 = null, arg2 = null, arg3 = null, arg4 = null;
    int argLen = args.length();

    if (argLen > 0) arg1 = args.getString(0);

    if (argLen > 1) arg2 = args.getString(1);

    if (argLen > 2) arg3 = args.getString(2);

    switch (action) {
      case "create directory":
        createDir(arg1, arg2, callback);
        break;
      case "create file":
        createFile(arg1, arg2, callback);
        break;
      case "open document file":
        openDocumentFile(arg1, callback);
        break;
      case "get image":
        getImage(arg1, callback);
        break;
      case "list volumes":
        getStorageVolumes(callback);
        break;
      case "storage permission":
        getStorageAccess(arg1, callback);
        break;
      case "read":
        readFile(arg1, callback);
        break;
      case "readAsText":
        readAsText(arg1, arg2, callback);
        break;
      case "write":
        writeFile(
          formatUri(arg1),
          args.optString(1),
          args.optBoolean(2),
          callback
        );
        break;
      case "writeText":
        writeText(arg1, arg2, arg3, callback);
        break;
      case "rename":
        rename(arg1, arg2, callback);
        break;
      case "delete":
        delete(formatUri(arg1), callback);
        break;
      case "copy":
        copy(arg1, arg2, callback);
        break;
      case "move":
        move(arg1, arg2, callback);
        break;
      case "get path":
        getPath(formatUri(arg1), arg2, callback);
        break;
      case "get terminal path":
        getTerminalPath(formatUri(arg1), callback);
        break;
      case "stage terminal workspace":
        stageTerminalWorkspace(formatUri(arg1), formatUri(arg2), callback);
        break;
      case "sync terminal workspace":
        syncTerminalWorkspace(arg1, callback);
        break;
      case "discard terminal workspace":
        discardTerminalWorkspace(arg1, callback);
        break;
      case "exists":
        exists(formatUri(arg1), callback);
        break;
      case "format uri":
        callback.success(formatUri(arg1));
        break;
      case "list directory":
        if (arg1.contains(SEPARATOR)) {
          String splittedStr[] = arg1.split(SEPARATOR, 2);
          arg1 = splittedStr[0];
          arg2 = splittedStr[1];
        }

        listDir(arg1, arg2, callback);

        break;
      case "stats":
        getStats(arg1, callback);
        break;
      case "watch file":
        watchFile(arg1, arg2, callback);
        break;
      case "unwatch file":
        unwatchFile(arg1);
        break;
      case "workspace scan":
        workspaceIndex.scan(
          args.optJSONObject(0) == null ? new JSONObject() : args.optJSONObject(0),
          callback
        );
        break;
      case "workspace update":
        workspaceIndex.update(
          args.optJSONObject(0) == null ? new JSONObject() : args.optJSONObject(0),
          callback
        );
        break;
      case "workspace search":
        workspaceIndex.search(
          args.optJSONObject(0) == null ? new JSONObject() : args.optJSONObject(0),
          callback
        );
        break;
      case "workspace query":
        workspaceIndex.query(
          args.optJSONObject(0) == null ? new JSONObject() : args.optJSONObject(0),
          callback
        );
        break;
      case "workspace cancel":
        workspaceIndex.cancel(arg1);
        callback.success("OK");
        break;
      case "workspace mark dirty":
        workspaceIndex.markDirty(args.optJSONArray(0));
        callback.success("OK");
        break;
      case "workspace clear":
        workspaceIndex.clear(args.optJSONArray(0));
        callback.success("OK");
        break;
      default:
        return false;
    }

    return true;
  }

  private String formatUri(String filename) {
    if (filename.contains(SEPARATOR)) {
      String splittedStr[] = filename.split(SEPARATOR, 2);
      String rootUri = splittedStr[0];
      String docId = splittedStr[1];

      Uri uri = getUri(rootUri, docId);

      return uri.toString();
    } else {
      return filename;
    }
  }

  private void watchFile(
    final String fileUri,
    final String id,
    final Callback listener
  ) {
    activity.runOnUiThread(
      new Runnable() {
        @Override
        public void run() {
          MyFileObserver observer;
          Uri uri = Uri.parse(fileUri);
          File file = new File(uri.getPath());

          if (!file.exists()) {
            listener.error("File not found");
            return;
          }

          if (SDK_INT >= 29) {
            observer = new MyFileObserver(file, listener);
          } else {
            observer = new MyFileObserver(fileUri, listener);
          }

          observer.startObserving();
          fileObservers.put(id, observer);
        }
      }
    );
  }

  private void unwatchFile(String id) {
    MyFileObserver observer = fileObservers.get(id);
    if (observer == null) return;
    observer.stopObserving();
    fileObservers.remove(id);
  }

  public void openDocumentFile(String mimeType, Callback callback) {
    Intent intent = new Intent();
    if (mimeType == null) mimeType = "*/*";
    intent.setAction(Intent.ACTION_OPEN_DOCUMENT);
    intent.addCategory(Intent.CATEGORY_OPENABLE);
    intent.setType(mimeType);
    intent.addFlags(
      Intent.FLAG_GRANT_READ_URI_PERMISSION |
        Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
    );
    activityResultCallback = callback;
    host.startActivityForResult(this, intent, this.OPEN_DOCUMENT);
  }

  public void getImage(String mimeType, Callback callback) {
    Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
    if (mimeType == null) mimeType = "image/*";

    intent.addCategory(Intent.CATEGORY_OPENABLE);
    intent.setType(mimeType);
    activityResultCallback = callback;
    host.startActivityForResult(this, intent, this.PICK_FROM_GALLERY);
  }

  public void getStorageVolumes(Callback callback) {
    try {
      JSONArray result = new JSONArray();

      if (SDK_INT >= 24) {
        for (StorageVolume volume : this.storageManager.getStorageVolumes()) {
          String name = volume.getDescription(this.context);
          String uuid = volume.getUuid();
          JSONObject volumeData = new JSONObject();
          if (name != null && uuid != null) {
            volumeData.put("uuid", uuid);
            volumeData.put("name", name);

            if (SDK_INT >= 30) {
              File file = volume.getDirectory();
              String path = file.getAbsolutePath();
              volumeData.put("path", path);
            }

            result.put(volumeData);
          }
        }
      } else {
        File file = Environment.getExternalStorageDirectory();
        if (
          Environment.getExternalStorageState(file) == Environment.MEDIA_MOUNTED
        ) {
          String name = file.getName();
          String path = file.getPath();
          String absolutePath = file.getAbsolutePath();
          JSONObject volumeData = new JSONObject();
          volumeData.put("name", name);
          volumeData.put("path", path);
          volumeData.put("absolutePath", absolutePath);
          result.put(volumeData);
        }
      }

      callback.success(result);
    } catch (JSONException e) {
      callback.error(e.toString());
    }
  }

  public void getStorageAccess(String SDCardUUID, Callback callback) {
    Intent intent = null;

    if (SDK_INT >= 24) {
      StorageVolume sdCard = null;

      for (StorageVolume volume : this.storageManager.getStorageVolumes()) {
        String uuid = volume.getUuid();
        if (uuid != null && uuid.equals(SDCardUUID)) {
          sdCard = volume;
        }
      }

      if (sdCard != null) {
        if (SDK_INT < 29) {
          intent = sdCard.createAccessIntent(null);
        } else if (SDK_INT >= 29) {
          intent = sdCard.createOpenDocumentTreeIntent();
        }
      }
    }

    if (intent == null) {
      REQUEST_CODE = DOCUMENT_TREE;
      intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
    }

    activityResultCallback = callback;
    host.startActivityForResult(this, intent, REQUEST_CODE);
  }

  public void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);

    if (activityResultCallback == null) {
      Log.e("SDcard", "activityResultCallback is null");
      return;
    }

    if (resultCode == Activity.RESULT_CANCELED) {
      activityResultCallback.error("Operation cancelled");
      return;
    }

    if (requestCode == PICK_FROM_GALLERY) {
      if (resultCode == Activity.RESULT_OK) {
        if (data == null) {
          activityResultCallback.error("No result returned from picker");
          return;
        }

        Uri uri = data.getData();

        if (uri == null && data.getClipData() != null) {
          if (data.getClipData().getItemCount() > 0) {
            uri = data.getClipData().getItemAt(0).getUri();
          }
        }

        if (uri == null) {
          activityResultCallback.error("No file selected");
        } else {
          activityResultCallback.success(uri.toString());
        }
      } else {
        activityResultCallback.error("Operation cancelled");
      }
      return;
    }

    if (requestCode == OPEN_DOCUMENT) {
      if (resultCode == Activity.RESULT_OK) {
        try {
          if (data == null) {
            activityResultCallback.error("No result returned from picker");
            return;
          }

          Uri uri = data.getData();

          if (uri == null) {
            activityResultCallback.error("No file selected");
            return;
          }

          boolean persistedUriPermission = takePermission(
            uri,
            data.getFlags()
          );
          DocumentFile file = DocumentFile.fromSingleUri(context, uri);
          JSONObject res = new JSONObject();

          res.put("length", file.length());
          res.put("type", file.getType());
          res.put("filename", file.getName());
          res.put("canWrite", canWrite(file.getUri()));
          res.put("uri", uri.toString());
          res.put("persistedUriPermission", persistedUriPermission);
          activityResultCallback.success(res);
        } catch (JSONException e) {
          activityResultCallback.error(e.toString());
        }
      }

      return;
    }

    if (requestCode == DOCUMENT_TREE || requestCode == ACCESS_INTENT) {
      if (
        requestCode == ACCESS_INTENT && resultCode == Activity.RESULT_CANCELED
      ) {
        activityResultCallback.error("Canceled");
        return;
      }

      try {
        if (data == null) {
          activityResultCallback.error("No result returned from picker");
          return;
        }

        Uri uri = data.getData();
        if (uri == null) {
          activityResultCallback.error("Empty uri");
          return;
        }

        takePermission(uri, data.getFlags());
        DocumentFile file = DocumentFile.fromTreeUri(context, uri);
        if (file != null && file.canWrite()) {
          activityResultCallback.success(uri.toString());
        } else {
          activityResultCallback.error(
            "No write permission: " + uri.toString()
          );
        }
      } catch (Exception error) {
        activityResultCallback.error(error.toString());
      }

      return;
    }
  }

  private void readFile(String filename, Callback callback) {
    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            try {
              Uri uri = Uri.parse(filename);
              InputStream is = context
                .getContentResolver()
                .openInputStream(uri);

              if (is == null) {
                callback.error("File not found");
                return;
              }
              ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
              final int bufferSize = 1024;
              byte[] buffer = new byte[bufferSize];
              int bytesRead = 0;
              while ((bytesRead = is.read(buffer, 0, bufferSize)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
              }
              is.close();
              callback.success(outputStream.toByteArray());
            } catch (Exception e) {
              callback.error(e.toString());
            }
          }
        }
      );
  }

  private void readAsText(final String filename, final String encoding, final Callback callback) {
    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            try {
              String formattedUri = formatUri(filename);
              Uri uri = Uri.parse(formattedUri);
              
              String charSetName = encoding;
              if (charSetName == null || charSetName.isEmpty() || "auto".equalsIgnoreCase(charSetName)) {
                charSetName = "UTF-8";
              }
              if (!Charset.isSupported(charSetName)) {
                callback.error("Charset not supported: " + charSetName);
                return;
              }
              Charset charset = Charset.forName(charSetName);

              InputStream is = context
                .getContentResolver()
                .openInputStream(uri);

              if (is == null) {
                callback.error("File not found");
                return;
              }

              StringBuilder sb = new StringBuilder();
              try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, charset))) {
                char[] buffer = new char[8192];
                int charsRead;
                while ((charsRead = reader.read(buffer)) != -1) {
                  sb.append(buffer, 0, charsRead);
                }
              }
              callback.success(sb.toString());
            } catch (Exception e) {
              callback.error(e.toString());
            }
          }
        }
      );
  }

  private void writeText(
    final String filename,
    final String content,
    final String encoding,
    final Callback callback
  ) {
    final Context context = this.context;

    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            try {
              String formattedUri = formatUri(filename);
              DocumentFile file = getFile(formattedUri);
              if (file == null) {
                callback.error("File not found.");
                return;
              }
              if (canWrite(file.getUri())) {
                String charSetName = encoding;
                if (charSetName == null || charSetName.isEmpty() || "auto".equalsIgnoreCase(charSetName)) {
                  charSetName = "UTF-8";
                }
                if (!Charset.isSupported(charSetName)) {
                  callback.error("Charset not supported: " + charSetName);
                  return;
                }
                Charset charset = Charset.forName(charSetName);

                try (OutputStream op = context
                  .getContentResolver()
                  .openOutputStream(file.getUri(), "rwt")) {
                  byte[] bytes = content.getBytes(charset);
                  op.write(bytes);
                  op.flush();
                }
                callback.success("OK");
              } else {
                callback.error("No write permission");
              }
            } catch (Exception e) {
              callback.error(e.toString());
            }
          }
        }
      );
  }

  private void writeFile(
    final String filename,
    final String content,
    final Boolean isArrayBuffer,
    final Callback callback
  ) {
    final Context context = this.context;

    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            try {
              DocumentFile file = getFile(filename);
              if (file == null) {
                callback.error("File not found.");
                return;
              }
              if (canWrite(file.getUri())) {
                OutputStream op = context
                  .getContentResolver()
                  .openOutputStream(file.getUri(), "rwt");

                PrintWriter pw = new PrintWriter(op, true);

                if (isArrayBuffer) {
                  byte[] bytes = Base64.decode(content, Base64.DEFAULT);
                  // write bytes to file
                  op.write(bytes);
                } else {
                  pw.print(content);
                }

                pw.flush();
                pw.close();
                op.close();
                callback.success("OK");
              } else {
                callback.error("No write permission");
              }
            } catch (Exception e) {
              callback.error(e.toString());
            }
          }
        }
      );
  }

  private void createDir(String parent, String name, Callback callback) {
    create(parent, name, Document.MIME_TYPE_DIR, callback);
  }

  private void createFile(
    String parent,
    String name,
    Callback callback
  ) {
    String mimeType = URLConnection.guessContentTypeFromName(name);
    String ext = FilenameUtils.getExtension(name);

    if (mimeType == null && ext != null) mimeType = "text/" + ext;
    else mimeType = "text/plain";

    create(parent, name, mimeType, callback);
  }

  private void create(
    String parent,
    String name,
    String mimeType,
    Callback callback
  ) {
    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            try {
              String srcUri = null, docId = null;
              Uri parentUri = null;

              if (parent.contains(SEPARATOR)) {
                String splittedStr[] = parent.split(SEPARATOR, 2);
                srcUri = splittedStr[0];
                docId = splittedStr[1];
                parentUri = getUri(srcUri, docId);
              } else {
                srcUri = parent;
                parentUri = Uri.parse(srcUri);
                docId = DocumentsContract.getTreeDocumentId(parentUri);
                parentUri = DocumentsContract.buildDocumentUriUsingTree(
                  parentUri,
                  docId
                );
              }

              ContentResolver contentResolver = context.getContentResolver();
              Uri newDocumentUri = DocumentsContract.createDocument(
                contentResolver,
                parentUri,
                mimeType,
                name
              );
              DocumentFile file = DocumentFile.fromTreeUri(
                context,
                newDocumentUri
              );
              Log.i("SDcard", "Uri: " + newDocumentUri.toString());
              if (!name.equals(file.getName()) && file.renameTo(name)) {
                newDocumentUri = file.getUri();
              }

              docId = DocumentsContract.getDocumentId(newDocumentUri);
              if (newDocumentUri != null) {
                callback.success(srcUri + SEPARATOR + docId);
              } else {
                callback.error("Unable to create " + parent);
              }
            } catch (Exception e) {
              Log.e("CREATE_FILE", "Unable to create file", e);
              callback.error(e.toString());
            }
          }
        }
      );
  }

  private void rename(
    String filename,
    String newFile,
    Callback callback
  ) {
    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            String srcUri = null, docId = null;
            Uri fileUri = null;
            if (filename.contains(SEPARATOR)) {
              String splittedStr[] = filename.split(SEPARATOR, 2);
              srcUri = splittedStr[0];
              docId = splittedStr[1];
              fileUri = getUri(srcUri, docId);
            } else {
              srcUri = filename;
              fileUri = Uri.parse(filename);
            }

            try {
              DocumentFile file = DocumentFile.fromTreeUri(context, fileUri);
              // If only case change, OS adds '(<number>)' as suffix, to avoid that we need to rename to a temporary name first
              if (newFile.equalsIgnoreCase(file.getName())) {
                file.renameTo(newFile + "_temp");
              }

              if (file.renameTo(newFile)) {
                String name = file.getName();
                docId = DocumentsContract.getDocumentId(file.getUri());
                callback.success(srcUri + SEPARATOR + docId);
                return;
              }

              callback.error("Unable to rename: " + filename);
            } catch (Exception e) {
              callback.error(e.getMessage());
            }
          }
        }
      );
  }

  private void delete(String filename, Callback callback) {
    final ContentResolver contentResolver = context.getContentResolver();

    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            Uri fileUri = Uri.parse(filename);

            try {
              boolean fileDeleted = DocumentsContract.deleteDocument(
                contentResolver,
                fileUri
              );

              if (fileDeleted) {
                callback.success(filename);
              } else {
                callback.error("Unable to delete file " + filename);
              }
            } catch (FileNotFoundException | RuntimeException e) {
              callback.error(e.toString());
            }
          }
        }
      );
  }

  private void move(String src, String dest, final Callback callback) {
    final ContentResolver contentResolver = this.context.getContentResolver();
    final String splittedStr[] = src.split(SEPARATOR, 2);
    final String rootUri = splittedStr[0];
    final String srcId = splittedStr[1];
    final String destId = dest.split(SEPARATOR, 2)[1];

    host
      .getThreadPool()
      .execute(
        new Runnable() {
          @Override
          public void run() {
            try {
              Uri newUri = copy(rootUri, srcId, destId);
              if (newUri == null) callback.error("Unable to copy " + src);
              else {
                DocumentsContract.deleteDocument(
                  contentResolver,
                  getUri(rootUri, srcId)
                );
                callback.success(
                  rootUri + SEPARATOR + DocumentsContract.getDocumentId(newUri)
                );
              }
            } catch (Exception e) {
              callback.error(e.toString());
            }
          }
        }
      );
  }

  private void copy(String src, String dest, final Callback callback) {
    final String splittedStr[] = src.split(SEPARATOR, 2);
    final String srcUri = splittedStr[0];
    final String srcId = splittedStr[1];
    final String destId = dest.split(SEPARATOR, 2)[1];

    host
      .getThreadPool()
      .execute(
        new Runnable() {
          @Override
          public void run() {
            try {
              Uri newUri = copy(srcUri, srcId, destId);
              if (newUri == null) {
                callback.error("Unable to copy " + src);
              } else {
                callback.success(
                  srcUri + SEPARATOR + DocumentsContract.getDocumentId(newUri)
                );
              }
            } catch (Exception e) {
              callback.error(e.toString());
            }
          }
        }
      );
  }

  private Uri copy(String root, String srcId, String destId)
    throws IOException, FileNotFoundException {
    Uri srcUri = getUri(root, srcId);
    Uri destUri = getUri(root, destId);
    DocumentFile src = getFile(srcUri);
    DocumentFile dest = getFile(destUri);
    ContentResolver contentResolver = context.getContentResolver();

    if (src.isFile()) {
      Uri newUri = copyFile(src, dest);
      if (newUri == null) return null;
      else return newUri;
    } else {
      destUri = DocumentsContract.createDocument(
        contentResolver,
        destUri,
        Document.MIME_TYPE_DIR,
        src.getName()
      );
      destId = DocumentsContract.getDocumentId(destUri);

      Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
        Uri.parse(root),
        srcId
      );
      Cursor c = contentResolver.query(
        childrenUri,
        new String[] { Document.COLUMN_DOCUMENT_ID },
        null,
        null,
        null
      );
      if (c != null) {
        while (c.moveToNext()) {
          String docId = c.getString(0);
          copy(root, docId, destId);
        }
        c.close();
        return destUri;
      } else {
        DocumentsContract.deleteDocument(contentResolver, destUri);
        return null;
      }
    }
  }

  private Uri copyFile(DocumentFile src, DocumentFile dest)
    throws IOException, FileNotFoundException {
    ContentResolver contentResolver = this.context.getContentResolver();

    Uri newFileUri = DocumentsContract.createDocument(
      contentResolver,
      dest.getUri(),
      src.getType(),
      src.getName()
    );
    DocumentFile newFile = getFile(newFileUri);
    InputStream is = contentResolver.openInputStream(src.getUri());
    OutputStream os = contentResolver.openOutputStream(newFile.getUri(), "rwt");

    if (is == null || os == null) {
      DocumentsContract.deleteDocument(contentResolver, newFileUri);
      return null;
    }

    IOUtils.copy(is, os);

    is.close();
    os.close();

    if (src.length() == newFile.length()) return newFile.getUri();
    else {
      DocumentsContract.deleteDocument(contentResolver, newFileUri);
      return null;
    }
  }

  private void listDir(String src, String parentId, Callback callback) {
    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            ContentResolver contentResolver = context.getContentResolver();
            String parentDocId = parentId;
            JSONArray result = new JSONArray();
            Cursor cursor = null;

            try {
              Uri srcUri = Uri.parse(src);

              if (parentDocId == null) {
                if (!DocumentsContract.isTreeUri(srcUri)) {
                  Log.w("sdCard", "Cannot list non-tree URI: " + src);
                  callback.error("Cannot read directory.");
                  return;
                }
                parentDocId = DocumentsContract.getTreeDocumentId(srcUri);
              }

              Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                srcUri,
                parentDocId
              );

              cursor = contentResolver.query(
                childrenUri,
                new String[] {
                  Document.COLUMN_DOCUMENT_ID,
                  Document.COLUMN_DISPLAY_NAME,
                  Document.COLUMN_MIME_TYPE,
                },
                null,
                null,
                null
              );
            } catch (
              NullPointerException
              | SecurityException
              | IllegalArgumentException
              | Error e
            ) {
              Log.d("sdCard", "lsDir: " + src);
              Log.e("sdCard", "lsDir", e);
              callback.error("Cannot read directory.");
              return;
            }

            if (cursor == null) {
              callback.error("Cannot read directory.");
              return;
            }

            try {
              while (cursor.moveToNext()) {
                JSONObject fileData = new JSONObject();
                String docId = cursor.getString(0);
                String name = cursor.getString(1);
                String mime = cursor.getString(2);
                boolean isDirectory = isDirectory(mime);

                fileData.put("name", name);
                fileData.put("mime", mime);
                fileData.put("isDirectory", isDirectory);
                fileData.put("isFile", !isDirectory);
                fileData.put("uri", src + SEPARATOR + docId); // TODO: Deprecate in future
                fileData.put("url", src + SEPARATOR + docId);
                result.put(fileData);
              }

              callback.success(result);
            } catch (JSONException e) {
              callback.error(e.toString());
            } finally {
              if (cursor != null) {
                try {
                  cursor.close();
                } catch (RuntimeException re) {
                  throw re;
                } catch (Exception ignore) {
                  // ignore exception
                }
              }
            }
          }
        }
      );
  }

  private boolean isDirectory(String mimeType) {
    return DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType);
  }

  private void getStats(String filename, Callback callback) {
    host
      .getThreadPool()
      .execute(
        new Runnable() {
          public void run() {
            String fileUri = formatUri(filename);

            try {
              DocumentFile file = getFile(fileUri);

              JSONObject result = new JSONObject();
              result.put("exists", file.exists());
              result.put("canRead", file.canRead());
              result.put("canWrite", canWrite(file.getUri()));
              result.put("name", file.getName());
              result.put("length", file.length());
              result.put("type", file.getType());
              result.put("isFile", file.isFile());
              result.put("isDirectory", file.isDirectory());
              result.put("isVirtual", file.isVirtual());
              result.put("lastModified", file.lastModified());
              result.put("url", file.getUri().toString());

              callback.success(result);
            } catch (Exception e) {
              callback.error(e.getMessage());
            }
          }
        }
      );
  }

  private Uri getUri(String src, String docId) {
    Uri srcUri = Uri.parse(src);
    String srcId = DocumentsContract.getTreeDocumentId(srcUri);
    srcUri = DocumentsContract.buildDocumentUriUsingTree(srcUri, srcId);
    return DocumentsContract.buildDocumentUriUsingTree(srcUri, docId);
  }

  private void exists(String path, Callback callback) {
    DocumentFile file = DocumentFile.fromSingleUri(context, Uri.parse(path));

    if (file == null) {
      callback.error("Unable to get file");
    } else {
      if (file.exists()) {
        callback.success("TRUE");
      } else {
        callback.success("FALSE");
      }
    }
  }

  private void error(String err, Callback callback) {
    callback.error("ERROR: " + err);
  }

  private void getPath(String uriString, String src, Callback callback) {
    try {
      DocumentFile file = geRelativeDocumentFile(uriString, src);

      if (file == null) {
        callback.error("Unable to get file");
      } else {
        Uri uri = file.getUri();
        String path = uri.getPath();

        if (path != null) {
          callback.success(uri.toString());
        } else {
          callback.error("Unable to get path");
        }
      }
    } catch (Exception e) {
      callback.error(e.getMessage());
    }
  }

  /**
   * Resolve an external-storage SAF document to its real shared filesystem path.
   * Only Android's external-storage provider is supported. Other providers do
   * not promise that a content URI maps to a path visible to the terminal.
   */
  private void getTerminalPath(String uriString, Callback callback) {
    try {
      Uri uri = Uri.parse(uriString);
      if (!"com.android.externalstorage.documents".equals(uri.getAuthority())) {
        throw new IOException("This document provider does not expose a terminal filesystem path.");
      }

      String documentId;
      if (DocumentsContract.isDocumentUri(context, uri)) {
        documentId = DocumentsContract.getDocumentId(uri);
      } else if (DocumentsContract.isTreeUri(uri)) {
        documentId = DocumentsContract.getTreeDocumentId(uri);
      } else {
        throw new IOException("Unsupported external-storage document URI.");
      }

      String[] parts = documentId.split(":", 2);
      if (parts.length != 2) {
        throw new IOException("Invalid external-storage document identifier.");
      }

      String volumeId = parts[0];
      File volumeRoot = null;
      if ("primary".equalsIgnoreCase(volumeId)) {
        volumeRoot = Environment.getExternalStorageDirectory();
      } else if (SDK_INT >= 30) {
        for (StorageVolume volume : storageManager.getStorageVolumes()) {
          if (volumeId.equalsIgnoreCase(volume.getUuid())) {
            volumeRoot = volume.getDirectory();
            break;
          }
        }
      }

      if (volumeRoot == null) {
        throw new IOException("This storage volume cannot be mapped to a terminal path on this Android version.");
      }

      File canonicalRoot = volumeRoot.getCanonicalFile();
      File target = new File(canonicalRoot, parts[1]).getCanonicalFile();
      String rootPath = canonicalRoot.getPath();
      if (!target.equals(canonicalRoot) &&
          !target.getPath().startsWith(rootPath + File.separator)) {
        throw new IOException("The document path escapes its selected storage volume.");
      }
      if (!target.exists() || !target.canRead()) {
        throw new IOException("The selected document is not readable by the terminal.");
      }

      callback.success(target.getAbsolutePath());
    } catch (Exception e) {
      callback.error(e.getMessage() == null ? e.toString() : e.getMessage());
    }
  }

  /**
   * Copy a SAF project into app-owned external storage, which is visible to
   * the PRoot terminal through its /storage bind. Keep the source tree handle
   * so successful runs can explicitly synchronize files back.
   */
  private void stageTerminalWorkspace(String rootUri, String fileUri, Callback callback) {
    try {
      Uri root = Uri.parse(rootUri);
      Uri active = Uri.parse(fileUri);
      if (!"content".equals(active.getScheme())) throw new IOException("Only Android SAF documents can use the synchronized staging bridge.");
      boolean treeMode = DocumentsContract.isTreeUri(root) &&
        root.getAuthority().equals(active.getAuthority());
      DocumentFile sourceRoot = null;
      DocumentFile sourceFile = null;
      String relative;
      boolean singleFile = !treeMode;

      if (treeMode) {
        String rootId = DocumentsContract.getTreeDocumentId(root);
        String activeId = DocumentsContract.getDocumentId(active);
        if (!activeId.equals(rootId) && !activeId.startsWith(rootId + "/")) {
          throw new IOException("The active file is outside the selected project folder.");
        }
        relative = activeId.equals(rootId) ? "" : activeId.substring(rootId.length() + 1);
        sourceRoot = DocumentFile.fromTreeUri(context, root);
        if (sourceRoot == null || !sourceRoot.isDirectory()) {
          throw new IOException("Unable to open the selected SAF project folder.");
        }
      } else {
        sourceFile = DocumentFile.fromSingleUri(context, active);
        if (sourceFile == null || !sourceFile.isFile()) {
          throw new IOException("Unable to open this SAF document for terminal staging.");
        }
        relative = sourceFile.getName();
        if (relative == null || relative.contains("/") || relative.equals(".") || relative.equals("..")) {
          throw new IOException("The SAF document has an invalid file name.");
        }
      }

      String id = java.util.UUID.randomUUID().toString();
      File base = new File(context.getExternalFilesDir(null), ".acode-runner");
      File stagedRoot = new File(base, id);
      if (!stagedRoot.mkdirs() && !stagedRoot.isDirectory()) {
        throw new IOException("Unable to create the terminal staging directory.");
      }
      File activeFile;
      if (treeMode) {
        copyDocumentTreeToFile(sourceRoot, stagedRoot);
        activeFile = relative.isEmpty() ? stagedRoot : new File(stagedRoot, relative);
      } else {
        activeFile = new File(stagedRoot, relative);
        copyDocumentTreeToFile(sourceFile, activeFile);
      }
      if (!activeFile.exists() || !activeFile.isFile()) {
        deleteRecursively(stagedRoot);
        throw new IOException("The active file could not be staged.");
      }
      terminalStages.put(id, new TerminalStage(sourceRoot, sourceFile, stagedRoot, activeFile, singleFile));
      JSONObject result = new JSONObject();
      result.put("id", id);
      result.put("rootPath", stagedRoot.getAbsolutePath());
      result.put("filePath", activeFile.getAbsolutePath());
      callback.success(result);
    } catch (Exception e) {
      callback.error(e.getMessage() == null ? e.toString() : e.getMessage());
    }
  }

  private boolean shouldSkipTerminalStageEntry(String name) {
    String lower = name.toLowerCase(java.util.Locale.ROOT);
    return lower.equals(".git") || lower.equals(".gradle") || lower.equals("build") ||
      lower.equals("dist") || lower.equals("target") || lower.equals("out") ||
      lower.equals("coverage") || lower.equals("__pycache__") ||
      lower.equals(".pytest_cache") || lower.equals(".cache") || lower.equals(".next");
  }

  private void copyDocumentTreeToFile(DocumentFile source, File target) throws IOException {
    if (source.isDirectory()) {
      if (!target.exists() && !target.mkdirs()) throw new IOException("Unable to create staged folder: " + target);
      for (DocumentFile child : source.listFiles()) {
        String name = child.getName();
        if (name == null || name.contains("/") || name.equals(".") || name.equals("..") || shouldSkipTerminalStageEntry(name)) continue;
        copyDocumentTreeToFile(child, new File(target, name));
      }
      return;
    }
    InputStream input = contentResolver.openInputStream(source.getUri());
    if (input == null) throw new IOException("Unable to read SAF file: " + source.getName());
    try (InputStream in = input; OutputStream out = new java.io.FileOutputStream(target)) {
      IOUtils.copy(in, out);
    }
  }

  private void copyFileToDocumentTree(File source, DocumentFile targetRoot) throws IOException {
    if (source.isDirectory()) {
      DocumentFile directory = targetRoot.findFile(source.getName());
      if (directory == null) directory = targetRoot.createDirectory(source.getName());
      if (directory == null) throw new IOException("Unable to create SAF folder: " + source.getName());
      File[] children = source.listFiles();
      if (children != null) for (File child : children) copyFileToDocumentTree(child, directory);
      return;
    }
    DocumentFile target = targetRoot.findFile(source.getName());
    if (target == null) target = targetRoot.createFile("application/octet-stream", source.getName());
    if (target == null) throw new IOException("Unable to create SAF file: " + source.getName());
    try (InputStream in = new java.io.FileInputStream(source);
         OutputStream out = contentResolver.openOutputStream(target.getUri(), "wt")) {
      if (out == null) throw new IOException("Unable to write SAF file: " + source.getName());
      IOUtils.copy(in, out);
    }
  }

  private void copyFileToDocumentFile(File source, DocumentFile target) throws IOException {
    try (InputStream in = new java.io.FileInputStream(source);
         OutputStream out = contentResolver.openOutputStream(target.getUri(), "wt")) {
      if (out == null) throw new IOException("Unable to write SAF document: " + target.getName());
      IOUtils.copy(in, out);
    }
  }

  private void syncTerminalWorkspace(String id, Callback callback) {
    TerminalStage stage = terminalStages.get(id);
    if (stage == null) {
      callback.error("The staged workspace is no longer available.");
      return;
    }
    try {
      File[] children = stage.stagedRoot.listFiles();
      if (stage.singleFile) {
        if (!stage.stagedFile.isFile()) {
          throw new IOException("The staged document is missing.");
        }
        copyFileToDocumentFile(stage.stagedFile, stage.sourceFile);
      } else if (children != null) {
        for (File child : children) copyFileToDocumentTree(child, stage.sourceRoot);
      }
      callback.success("OK");
    } catch (Exception e) {
      callback.error(e.getMessage() == null ? e.toString() : e.getMessage());
    }
  }

  private void discardTerminalWorkspace(String id, Callback callback) {
    TerminalStage stage = terminalStages.remove(id);
    if (stage != null) deleteRecursively(stage.stagedRoot);
    callback.success("OK");
  }

  private void deleteRecursively(File file) {
    if (file == null || !file.exists()) return;
    if (file.isDirectory()) {
      File[] children = file.listFiles();
      if (children != null) for (File child : children) deleteRecursively(child);
    }
    file.delete();
  }

  private DocumentFile geRelativeDocumentFile(String uri, String filename) {
    List<String> paths = new ArrayList<String>();
    DocumentFile file = null;

    file = DocumentFile.fromTreeUri(context, Uri.parse(uri));
    if (!canWrite(file.getUri())) {
      throw new RuntimeException("Cannot write file");
    }

    paths.addAll(Arrays.asList(filename.split("/")));

    while (paths.size() > 0) {
      String path = paths.remove(0);
      filename = TextUtils.join("/", paths);

      if (!path.equals("")) {
        file = file.findFile(path);

        if (file == null) return null;
      }
    }

    return file;
  }

  private DocumentFile getFile(Uri uri) {
    return getFile(uri.toString());
  }

  private DocumentFile getFile(String filePath) {
    Uri fileUri = Uri.parse(filePath);
    DocumentFile documentFile = null;

    if (filePath.matches("file:///(.*)")) {
      File file = new File(fileUri.getPath());
      documentFile = DocumentFile.fromFile(file);
    } else {
      documentFile = DocumentFile.fromSingleUri(context, fileUri);
    }

    return documentFile;
  }

  private boolean takePermission(Uri uri, int intentFlags) {
    int permissionFlags =
      intentFlags &
      (Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
        Intent.FLAG_GRANT_READ_URI_PERMISSION);

    if (permissionFlags == 0) return false;

    try {
      contentResolver = context.getContentResolver();
      contentResolver.takePersistableUriPermission(uri, permissionFlags);
      return true;
    } catch (SecurityException | IllegalArgumentException error) {
      Log.w("SDcard", "Unable to persist URI permission for " + uri, error);
      return false;
    }
  }

  public boolean canWrite(Uri uri) {
    boolean canWrite = false;
    try {
      // if the file is not writable this throws a SecurityException
      OutputStream os = context
        .getContentResolver()
        .openOutputStream(uri, "wa");

      if (os == null) return false;

      os.close(); // we don't actually want to write anything, so we close immediately
      canWrite = true;
    } catch (
      SecurityException | IllegalArgumentException | IOException ignored
    ) {
      // if we don't have write-permission or the file doesn't exist, canWrite can stay on false
    }
    return canWrite;
  }
}

class MyFileObserver extends FileObserver {

  private Callback listener;
  private static final int mask =
    (FileObserver.DELETE_SELF | FileObserver.MODIFY | FileObserver.MOVE_SELF);

  public MyFileObserver(String path, Callback listener) {
    super(path, mask);
    this.listener = listener;
    Log.d("MyFileObserver", "MyFileObserver: " + path);
  }

  public MyFileObserver(File file, Callback listener) {
    super(file, mask);
    this.listener = listener;
    Log.d("MyFileObserver", "MyFileObserver: " + file.getAbsolutePath());
  }

  @Override
  public void onEvent(int event, String path) {
    Log.d("MyFileObserver", "onEvent: " + event);
    Payload result = new Payload(Payload.Status.OK);
    result.setKeepCallback(true);
    listener.sendPayload(result);
  }

  public void startObserving() {
    startWatching();
  }

  public void stopObserving() {
    stopWatching();
  }
}
