package io.github.them3dium.mareshine;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;

import static io.github.them3dium.mareshine.L.t;

// Android's file and folder pickers. Some devices have none for a document
// (the system's Files app switched off or taken out, as on some Samsungs):
// starting one there threw ActivityNotFoundException and closed the app.
// A file is then picked with any app that offers files (GET_CONTENT, such as
// a file manager); with none at all, the player is told.
final class Pickers {
    private Pickers() {}

    // A file of any type, opened for reading (onActivityResult gets its Uri)
    static void openFile(Activity a, int request) {
        openFile(a, request, null);
    }

    // A mod's download or its unpacked patch (.7z, .zip, .xdelta). Pickers
    // know an .xdelta, and often a .7z, only as "some file", so that type
    // stays in; a disc image under a type of its own (.iso) is greyed out.
    static final String[] MOD_DOWNLOADS = {"application/x-7z-compressed", "application/zip",
        "application/x-zip-compressed", "application/x-xdelta", "application/vnd.xdelta", "application/octet-stream"};

    // The same, with the types the picker should offer (it may ignore them)
    static void openFile(Activity a, int request, String[] types) {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        open.addCategory(Intent.CATEGORY_OPENABLE);
        open.setType("*/*");
        if (types != null) open.putExtra(Intent.EXTRA_MIME_TYPES, types);
        try {
            a.startActivityForResult(open, request);
            return;
        } catch (ActivityNotFoundException ignored) {
        }
        Intent get = new Intent(Intent.ACTION_GET_CONTENT);
        get.addCategory(Intent.CATEGORY_OPENABLE);
        get.setType("*/*");
        if (types != null) get.putExtra(Intent.EXTRA_MIME_TYPES, types);
        start(a, get, request);
    }

    // Any picker; false, with a notice, when the device has none
    static boolean start(Activity a, Intent i, int request) {
        try {
            a.startActivityForResult(i, request);
            return true;
        } catch (ActivityNotFoundException e) {
            Notice.show(a, t("This device has no file picker."), true);
            return false;
        }
    }
}
