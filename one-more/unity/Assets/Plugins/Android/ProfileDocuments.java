package game.onemore.unity;

import android.app.Activity;
import android.app.Fragment;
import android.content.ContentResolver;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class ProfileDocuments extends Fragment {
    private static final String TAG = "one-more-profile-picker";
    private static final String EXPORT = "export";
    private static final int REQUEST = 1;
    private static final int MAX_BYTES = 64 * 1024;
    private static final AtomicBoolean pending = new AtomicBoolean();
    private static final AtomicReference<String[]> result = new AtomicReference<>();

    public static boolean open(Activity activity) {
        return start(activity, null);
    }

    public static boolean save(Activity activity, String document) {
        if (document == null || document.length() > ((MAX_BYTES + 2) / 3) * 4)
            return false;
        return start(activity, document);
    }

    public static boolean isPending() {
        return pending.get();
    }

    public static String[] takeResult() {
        String[] answer = result.getAndSet(null);
        if (answer != null) pending.set(false);
        return answer;
    }

    private static boolean start(Activity activity, String document) {
        if (activity == null || !pending.compareAndSet(false, true))
            return false;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed() || activity.getFragmentManager().isStateSaved()) {
                finish("unavailable", "");
                return;
            }
            ProfileDocuments picker = new ProfileDocuments();
            Bundle args = new Bundle();
            args.putString(EXPORT, document);
            picker.setArguments(args);
            try {
                activity.getFragmentManager().beginTransaction().add(picker, TAG).commitNow();
                Intent intent = new Intent(document == null ? Intent.ACTION_OPEN_DOCUMENT : Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType(document == null ? "*/*" : "application/octet-stream");
                if (document != null) intent.putExtra(Intent.EXTRA_TITLE, "one-more-records.cfg");
                picker.startActivityForResult(intent, REQUEST);
            } catch (RuntimeException error) {
                picker.detachPicker();
                finish("unavailable", "");
            }
        });
        return true;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        pending.set(true);
    }

    @Override public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST) return;
        Activity activity = getActivity();
        String document = getArguments().getString(EXPORT);
        detachPicker();
        Uri uri = data == null ? null : data.getData();
        if (activity == null || resultCode != Activity.RESULT_OK || uri == null) {
            finish("cancelled", "");
            return;
        }
        ContentResolver resolver = activity.getApplicationContext().getContentResolver();
        new Thread(() -> transfer(resolver, uri, document), "one-more-profile-io").start();
    }

    private void detachPicker() {
        if (isAdded()) getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
    }

    private static void transfer(ContentResolver resolver, Uri uri, String document) {
        try {
            if (document == null) {
                try (InputStream input = resolver.openInputStream(uri)) {
                    if (input == null) throw new IOException("Missing profile");
                    byte[] data = readProfile(input);
                    if (data == null) finish("too-large", "");
                    else finish("import", Base64.encodeToString(data, Base64.NO_WRAP));
                }
            } else {
                byte[] data = Base64.decode(document, Base64.DEFAULT);
                if (data.length == 0 || data.length > MAX_BYTES) {
                    finish("too-large", "");
                    return;
                }
                try (OutputStream output = resolver.openOutputStream(uri, "wt")) {
                    if (output == null) throw new IOException("Missing destination");
                    output.write(data);
                }
                finish("export", "");
            }
        } catch (IOException | RuntimeException error) {
            finish("io-error", "");
        }
    }

    static byte[] readProfile(InputStream input) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (data.size() + count > MAX_BYTES) return null;
            data.write(buffer, 0, count);
        }
        return data.toByteArray();
    }

    private static void finish(String status, String data) {
        result.set(new String[] { status, data });
    }
}
