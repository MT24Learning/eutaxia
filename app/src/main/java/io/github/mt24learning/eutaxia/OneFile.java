package io.github.mt24learning.eutaxia;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

/** Read access to one tapped file, for the app that shows it. Android lets nobody in without that tap. */
public class OneFile extends ContentProvider {
    static Uri of(String path) {
        return new Uri.Builder().scheme("content").authority("io.github.mt24learning.eutaxia.file").appendPath(path).build();
    }

    private static File fileOf(Uri uri) throws FileNotFoundException {
        try {
            File top = ThisPhone.storage().getCanonicalFile();
            File file = new File(top, uri.getLastPathSegment()).getCanonicalFile();
            if (file.getPath().startsWith(top.getPath() + "/")) return file;
        } catch (IOException noSuchFile) {
            // answered below
        }
        throw new FileNotFoundException();
    }

    static String typeOf(String path) {
        int dot = path.lastIndexOf('.');
        String type = dot < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(path.substring(dot + 1).toLowerCase(java.util.Locale.ROOT));
        return type == null ? "application/octet-stream" : type;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(fileOf(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] values, String order) {
        try {
            File file = fileOf(uri);
            MatrixCursor answer = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            answer.addRow(new Object[] {file.getName(), file.length()});
            return answer;
        } catch (FileNotFoundException gone) {
            return null;
        }
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return typeOf(uri.getLastPathSegment()); }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] of) { throw new UnsupportedOperationException(); }
}
