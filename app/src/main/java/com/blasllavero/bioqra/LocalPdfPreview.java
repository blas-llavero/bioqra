package com.blasllavero.bioqra;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.widget.ImageView;
import android.widget.Button;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.view.View;

/** Independent read-only preview; never resolves links or opens project data. */
final class LocalPdfPreview {
    private static final int MAX_EDGE = 1400;

    static String label(Activity activity, String ca, String es, String en) {
        String language = UiLanguage.language(activity);
        return "ca".equals(language) ? ca : "es".equals(language) ? es : en;
    }

    static void show(Activity activity, Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme())) return;
        ImageView view = new ImageView(activity);
        view.setAdjustViewBounds(true);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        TextView status = new TextView(activity);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setGravity(android.view.Gravity.CENTER);
        panel.addView(status);
        panel.addView(view, new LinearLayout.LayoutParams(-1, (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.45f)));
        LinearLayout controls = new LinearLayout(activity);
        Button prev = new Button(activity), next = new Button(activity), retry = new Button(activity);
        prev.setText(label(activity, "Anterior", "Anterior", "Previous"));
        next.setText(label(activity, "Següent", "Siguiente", "Next"));
        retry.setText(label(activity, "Torna-ho a provar", "Reintentar", "Retry"));
        for (Button button : new Button[]{prev, next}) {
            button.setAllCaps(false);
            controls.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        retry.setAllCaps(false);
        panel.addView(retry);
        panel.addView(controls);
        // Keep dismissal outside the scroll area, even when large text wraps the error.
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("PDF").setView(scroll)
                .setPositiveButton(android.R.string.ok, null).create();
        class Pager {
            int current = -1, total, target;
            boolean busy;
            String position() {
                return label(activity, "Pàgina ", "Página ", "Page ") + (current + 1) + " / " + total;
            }
            void refresh(boolean failed) {
                prev.setEnabled(!busy && current > 0);
                next.setEnabled(!busy && current >= 0 && current + 1 < total);
                retry.setVisibility(failed ? View.VISIBLE : View.GONE);
            }
            void load(int index) {
                if (busy || index < 0 || !dialog.isShowing()) return;
                busy = true;
                target = index;
                refresh(false);
                status.setText(label(activity, "S’està obrint…", "Abriendo…", "Opening…"));
                new Thread(() -> {
                    Bitmap rendered = null;
                    int count = 0;
                    try (ParcelFileDescriptor fd = activity.getContentResolver().openFileDescriptor(uri, "r")) {
                        if (fd == null) throw new java.io.IOException();
                        try (PdfRenderer renderer = new PdfRenderer(fd);
                             PdfRenderer.Page page = renderer.openPage(index)) {
                            count = renderer.getPageCount();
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
                    int pages = count;
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) {
                            if (output != null) output.recycle();
                            return;
                        }
                        busy = false;
                        if (output == null) {
                            status.setText(current < 0
                                    ? label(activity, "No s’ha pogut obrir el PDF.", "No se pudo abrir el PDF.", "Could not open the PDF.")
                                    : position() + "\n" + label(activity, "No s’ha pogut mostrar la pàgina sol·licitada.",
                                            "No se pudo mostrar la página solicitada.", "Could not show the requested page."));
                        } else {
                            current = index;
                            total = pages;
                            view.setImageBitmap(output);
                            view.setContentDescription(position());
                            status.setText(position());
                        }
                        refresh(output == null);
                        if (output != null) scroll.scrollTo(0, 0);
                    });
                }, "local-pdf-preview").start();
            }
        }
        Pager pager = new Pager();
        prev.setOnClickListener(v -> pager.load(pager.current - 1));
        next.setOnClickListener(v -> pager.load(pager.current + 1));
        retry.setOnClickListener(v -> pager.load(pager.target));
        dialog.setOnDismissListener(ignored -> view.setImageDrawable(null));
        dialog.show();
        pager.load(0);
    }
}
