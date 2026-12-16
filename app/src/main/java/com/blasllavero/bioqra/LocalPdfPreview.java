package com.blasllavero.bioqra;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.widget.ImageView;

/** Independent read-only preview; never resolves links or opens project data. */
final class LocalPdfPreview {
    private static final int MAX_EDGE = 1400;

    static String label(Activity activity, String ca, String es, String en) {
        String language = activity.getResources().getConfiguration().getLocales().get(0).getLanguage();
        return "ca".equals(language) ? ca : "es".equals(language) ? es : en;
    }

    static void show(Activity activity, Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme())) return;
        ImageView view = new ImageView(activity);
        view.setAdjustViewBounds(true);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        String title = label(activity, "Primera pàgina del PDF", "Primera página del PDF", "First PDF page");
        view.setContentDescription(title);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(title).setView(view)
                .setMessage(label(activity, "S’està obrint…", "Abriendo…", "Opening…"))
                .setPositiveButton(android.R.string.ok, null).create();
        Bitmap[] visible = {null};
        dialog.setOnDismissListener(ignored -> {
            view.setImageDrawable(null);
            if (visible[0] != null) {
                visible[0].recycle();
                visible[0] = null;
            }
        });
        dialog.show();
        new Thread(() -> {
            Bitmap rendered = null;
            try (ParcelFileDescriptor fd = activity.getContentResolver().openFileDescriptor(uri, "r")) {
                if (fd == null) throw new java.io.IOException();
                try (PdfRenderer renderer = new PdfRenderer(fd);
                     PdfRenderer.Page page = renderer.openPage(0)) {
                    double scale = Math.min(1.0, MAX_EDGE / (double) Math.max(page.getWidth(), page.getHeight()));
                    rendered = Bitmap.createBitmap(Math.max(1, (int) (scale * page.getWidth())),
                            Math.max(1, (int) (scale * page.getHeight())), Bitmap.Config.ARGB_8888);
                    rendered.eraseColor(android.graphics.Color.WHITE);
                    page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                }
            } catch (Exception ex) {
                if (rendered != null) rendered.recycle();
                rendered = null;
            }
            Bitmap output = rendered;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) {
                    if (output != null) output.recycle();
                } else if (output == null) {
                    dialog.setMessage(label(activity, "No s’ha pogut obrir el PDF.", "No se pudo abrir el PDF.",
                            "Could not open the PDF."));
                } else {
                    visible[0] = output;
                    dialog.setMessage("");
                    view.setImageBitmap(output);
                }
            });
        }, "local-pdf-preview").start();
    }
}
